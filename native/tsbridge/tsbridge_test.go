package tsbridge

import (
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"testing"

	"tailscale.com/logpolicy"
	"tailscale.com/net/netmon"
)

func TestStatusInitialJSON(t *testing.T) {
	var s map[string]any
	if err := json.Unmarshal([]byte(Status()), &s); err != nil {
		t.Fatal(err)
	}
	for _, k := range []string{"state", "authURL", "dnsName", "ips", "certReady", "error"} {
		if _, ok := s[k]; !ok {
			t.Errorf("missing key %s in %v", k, s)
		}
	}
	if s["state"] != "Stopped" || s["certReady"] != false {
		t.Errorf("unexpected initial status %v", s)
	}
}

func TestStartValidation(t *testing.T) {
	cases := []struct {
		dir, host, key string
		port           int32
		tok            string
	}{
		{"", "h", "", 8080, "t"},
		{"/tmp/x", "", "", 8080, "t"},
		{"/tmp/x", "h", "", 0, "t"},
		{"/tmp/x", "h", "", 70000, "t"},
		{"/tmp/x", "h", "", 8080, ""},
	}
	for i, c := range cases {
		if err := Start(c.dir, c.host, c.key, c.port, c.tok); err == nil {
			t.Errorf("case %d: want error", i)
		}
	}
	Stop() // no-op, must not hang or panic
}

func TestProxyHeadersAndPath(t *testing.T) {
	var gotPath, gotTok, gotRemote, gotBody string
	up := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotPath = r.URL.Path
		gotTok = r.Header.Get("x-jime-tailscale-token")
		gotRemote = r.Header.Get("x-jime-remote-addr")
		b, _ := io.ReadAll(r.Body)
		gotBody = string(b)
		w.WriteHeader(http.StatusTeapot)
	}))
	defer up.Close()
	port, _ := strconv.Atoi(strings.TrimPrefix(up.URL, "http://127.0.0.1:"))

	h := proxyHandler(port, "sekret")
	req := httptest.NewRequest(http.MethodPost, "https://node.ts.net/mcp?x=1", strings.NewReader("hello"))
	req.RemoteAddr = "100.64.0.9:54321"
	req.Header.Set("X-Jime-Tailscale-Token", "spoofed")
	req.Header.Set("X-Jime-Remote-Addr", "spoofed")
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	if rec.Code != http.StatusTeapot {
		t.Fatalf("code %d", rec.Code)
	}
	if gotPath != "/mcp" || gotTok != "sekret" || gotRemote != "100.64.0.9:54321" || gotBody != "hello" {
		t.Fatalf("path=%q tok=%q remote=%q body=%q", gotPath, gotTok, gotRemote, gotBody)
	}

	rec2 := httptest.NewRecorder()
	h.ServeHTTP(rec2, httptest.NewRequest(http.MethodGet, "https://node.ts.net/other", nil))
	if rec2.Code != http.StatusNotFound {
		t.Fatalf("non-/mcp code %d, want 404", rec2.Code)
	}
}

func TestAndroidInterfaceFallbackRegistered(t *testing.T) {
	if _, ok := netmon.HookInterfacesFallback.GetOk(); !ok {
		t.Fatal("android interface fallback not registered; tsnet startup fails on Android with netlinkrib permission denied")
	}
}

// Android sandbox has no /tmp/HOME and cwd "/": without
// prepareStateEnv, logpolicy.LogsDir panics "no safe place found
// to store log state" inside tsnet startup (2027-01-02 device).
func TestPrepareStateEnvLogsDir(t *testing.T) {
	for _, k := range []string{"TS_LOGS_DIR", "TMPDIR", "XDG_CACHE_HOME", "HOME", "TS_NO_LOGS_NO_SUPPORT"} {
		t.Setenv(k, "")
		os.Unsetenv(k)
	}
	dir := t.TempDir()
	if err := prepareStateEnv(dir); err != nil {
		t.Fatal(err)
	}
	want := filepath.Join(dir, "logs")
	if got := logpolicy.LogsDir(t.Logf); got != want {
		t.Fatalf("LogsDir=%q want %q", got, want)
	}
	for _, sub := range []string{"logs", "tmp", "cache"} {
		if fi, err := os.Stat(filepath.Join(dir, sub)); err != nil || !fi.IsDir() {
			t.Fatalf("%s dir missing: %v", sub, err)
		}
	}
	if os.Getenv("TMPDIR") != filepath.Join(dir, "tmp") {
		t.Fatalf("TMPDIR=%q", os.Getenv("TMPDIR"))
	}
}
