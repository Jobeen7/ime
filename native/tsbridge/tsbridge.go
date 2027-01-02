// Package tsbridge embeds a tsnet node and reverse-proxies HTTPS
// requests on the tailnet to a loopback HTTP upstream.
//
// gomobile surface (all types are gomobile-supported):
//
//	Start(stateDir, hostname, authKey string, upstreamPort int32, internalToken string) error
//	Status() string // JSON
//	Stop()
package tsbridge

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"tailscale.com/client/local"
	"tailscale.com/envknob"
	"tailscale.com/tsnet"

	// Android app UIDs are denied NETLINK_ROUTE, so Go's
	// net.Interfaces fails with "route ip+net: netlinkrib:
	// permission denied" and tsnet startup dies in netmon.
	// androidbin registers netmon's fallback interface getter
	// (synthetic interface from outbound UDP source addresses)
	// plus Android DNS handling. tsnet does not link it by
	// default, and feature/condregister excludes android+cgo
	// builds (gomobile) because the official Android app fills
	// the getter from Java; an embedded tsnet must opt in here.
	_ "tailscale.com/feature/androidbin"
)

const (
	headerToken      = "X-Jime-Tailscale-Token"
	headerRemoteAddr = "X-Jime-Remote-Addr"
)

// statusSnapshot is the JSON returned by Status.
type statusSnapshot struct {
	State     string   `json:"state"`
	AuthURL   string   `json:"authURL"`
	DNSName   string   `json:"dnsName"`
	IPs       []string `json:"ips"`
	CertReady bool     `json:"certReady"`
	Error     string   `json:"error"`
}

type instance struct {
	srv          *tsnet.Server
	upstreamPort int
	internalTok  string

	ctx    context.Context
	cancel context.CancelFunc
	done   chan struct{} // closed when run() has fully cleaned up

	mu       sync.Mutex
	snapshot statusSnapshot
	httpSrv  *http.Server
	listener net.Listener
}

var (
	globalMu sync.Mutex
	current  *instance
	last     = statusSnapshot{State: "Stopped", IPs: []string{}}
)

// prepareStateEnv points every directory lookup tsnet makes at
// stateDir before the node starts. An Android app sandbox has no
// /tmp, no HOME/XDG_CACHE_HOME and cwd "/", so logpolicy.LogsDir
// falls through its whole chain and panics with "no safe place
// found to store log state" during srv.Start (2027-01-02 device).
// TS_LOGS_DIR is only honored when the directory already exists
// (logpolicy stats it, never creates it), so create it first.
// HOME/XDG_CACHE_HOME/TMPDIR cover UserCacheDir/UserHomeDir and
// os.MkdirTemp elsewhere in tsnet. Log upload is disabled: this
// is an IME, its logs stay on device (logcat via Logf).
func prepareStateEnv(stateDir string) error {
	dirs := map[string]string{
		"TS_LOGS_DIR":    filepath.Join(stateDir, "logs"),
		"TMPDIR":         filepath.Join(stateDir, "tmp"),
		"XDG_CACHE_HOME": filepath.Join(stateDir, "cache"),
		"HOME":           stateDir,
	}
	for k, d := range dirs {
		if err := os.MkdirAll(d, 0o700); err != nil {
			return fmt.Errorf("tsbridge: create %s dir: %w", k, err)
		}
		if err := os.Setenv(k, d); err != nil {
			return fmt.Errorf("tsbridge: set %s: %w", k, err)
		}
	}
	envknob.SetNoLogsNoSupport()
	return nil
}

// Start asynchronously starts the tsnet node. It returns after
// validation and launching the background goroutine; poll Status
// for progress (NeedsLogin/AuthURL, Running, certReady, error).
// authKey may be empty when state already exists or interactive
// login via the AuthURL from Status is intended.
func Start(stateDir, hostname, authKey string, upstreamPort int32, internalToken string) error {
	if strings.TrimSpace(stateDir) == "" {
		return errors.New("tsbridge: stateDir is empty")
	}
	if strings.TrimSpace(hostname) == "" {
		return errors.New("tsbridge: hostname is empty")
	}
	if upstreamPort < 1 || upstreamPort > 65535 {
		return fmt.Errorf("tsbridge: upstreamPort %d out of range", upstreamPort)
	}
	if internalToken == "" {
		return errors.New("tsbridge: internalToken is empty")
	}
	if err := os.MkdirAll(stateDir, 0o700); err != nil {
		return fmt.Errorf("tsbridge: create stateDir: %w", err)
	}
	if err := prepareStateEnv(stateDir); err != nil {
		return err
	}

	globalMu.Lock()
	defer globalMu.Unlock()
	if current != nil {
		return errors.New("tsbridge: already running (call Stop first)")
	}

	ctx, cancel := context.WithCancel(context.Background())
	inst := &instance{
		srv: &tsnet.Server{
			Dir:      stateDir,
			Hostname: hostname,
			AuthKey:  authKey,
			// Backend logs go to logcat: discarding them made a
			// native fatal invisible in diagnostics (2027-01-02
			// crash review). User-facing state is still Status.
			Logf:     log.Printf,
			UserLogf: log.Printf,
		},
		upstreamPort: int(upstreamPort),
		internalTok:  internalToken,
		ctx:          ctx,
		cancel:       cancel,
		done:         make(chan struct{}),
		snapshot:     statusSnapshot{State: "Starting", IPs: []string{}},
	}
	current = inst
	go inst.run()
	return nil
}

// Status returns the current status as JSON:
// {"state":...,"authURL":...,"dnsName":...,"ips":[...],"certReady":bool,"error":...}
// state is the tsnet backend state (NoState, NeedsLogin,
// NeedsMachineAuth, Stopped, Starting, Running).
func Status() string {
	globalMu.Lock()
	inst := current
	snap := last
	globalMu.Unlock()
	if inst != nil {
		inst.mu.Lock()
		snap = inst.snapshot
		inst.mu.Unlock()
	}
	if snap.IPs == nil {
		snap.IPs = []string{}
	}
	b, err := json.Marshal(snap)
	if err != nil { // cannot happen for this struct; keep a valid JSON fallback
		return `{"state":"Stopped","authURL":"","dnsName":"","ips":[],"certReady":false,"error":"status marshal failed"}`
	}
	return string(b)
}

// Stop shuts the node down and blocks until cleanup finishes.
// It is a no-op when not running. Call it off the UI thread:
// tsnet Close performs a best-effort state flush.
func Stop() {
	globalMu.Lock()
	inst := current
	current = nil
	globalMu.Unlock()
	if inst == nil {
		return
	}
	inst.cancel()
	inst.mu.Lock()
	httpSrv, listener := inst.httpSrv, inst.listener
	inst.mu.Unlock()
	if httpSrv != nil {
		_ = httpSrv.Close()
	}
	if listener != nil {
		_ = listener.Close()
	}
	// Bounded wait: a wedged run() must not block Stop forever
	// (callers may be on a thread the system is waiting on).
	select {
	case <-inst.done:
	case <-time.After(10 * time.Second):
		log.Printf("tsbridge: stop timed out waiting for run()")
	}

	inst.mu.Lock()
	snap := inst.snapshot
	inst.mu.Unlock()
	snap.State = "Stopped"
	snap.CertReady = false
	globalMu.Lock()
	if current == nil {
		last = snap
	}
	globalMu.Unlock()
}

func (inst *instance) setError(err error) {
	inst.mu.Lock()
	if err == nil {
		inst.snapshot.Error = ""
	} else {
		inst.snapshot.Error = err.Error()
	}
	inst.mu.Unlock()
}

func (inst *instance) run() {
	// A panic here would abort the whole IME process (same process
	// as the keyboard); recover and surface it via Status instead.
	defer func() {
		if r := recover(); r != nil {
			log.Printf("tsbridge: recovered panic in run: %v", r)
			inst.mu.Lock()
			inst.snapshot.State = "Stopped"
			inst.snapshot.Error = fmt.Sprintf("panic: %v", r)
			inst.mu.Unlock()
		}
	}()
	defer close(inst.done)
	defer func() {
		// Close must not run concurrently with Start; run() is the
		// only goroutine that calls either, in sequence.
		_ = inst.srv.Close()
	}()

	if err := inst.srv.Start(); err != nil {
		inst.mu.Lock()
		inst.snapshot.State = "Stopped"
		inst.snapshot.Error = err.Error()
		inst.mu.Unlock()
		return
	}
	lc, err := inst.srv.LocalClient()
	if err != nil {
		inst.setError(err)
		return
	}

	var (
		listening   bool
		certOK      bool
		nextListen  time.Time
		nextCertTry time.Time
	)
	ticker := time.NewTicker(time.Second)
	defer ticker.Stop()
	for {
		inst.pollOnce(lc)

		inst.mu.Lock()
		state := inst.snapshot.State
		dnsName := inst.snapshot.DNSName
		inst.mu.Unlock()

		now := time.Now()
		if state == "Running" && !listening && !now.Before(nextListen) {
			// ListenTLS blocks in Up() until Running and fails if
			// MagicDNS or HTTPS certs are not enabled on the
			// tailnet; we only call it after observing Running,
			// and retry so enabling HTTPS later recovers without
			// a restart.
			ln, err := inst.srv.ListenTLS("tcp", ":443")
			if err != nil {
				inst.setError(err)
				nextListen = now.Add(15 * time.Second)
			} else {
				listening = true
				inst.setError(nil)
				inst.serve(ln)
			}
		}
		if listening && !certOK && dnsName != "" && !now.Before(nextCertTry) {
			// Pre-warm the ACME cert so certReady means a real
			// certificate is cached, not merely that the listener
			// exists (ListenTLS fetches lazily on handshake).
			if err := inst.prewarmCert(lc, dnsName); err != nil {
				inst.setError(fmt.Errorf("cert: %w", err))
				nextCertTry = now.Add(30 * time.Second)
			} else {
				certOK = true
				inst.mu.Lock()
				inst.snapshot.CertReady = true
				inst.snapshot.Error = ""
				inst.mu.Unlock()
			}
		}

		select {
		case <-inst.ctx.Done():
			return
		case <-ticker.C:
		}
	}
}

func (inst *instance) pollOnce(lc *local.Client) {
	ctx, cancel := context.WithTimeout(inst.ctx, 5*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil {
		if inst.ctx.Err() == nil {
			inst.setError(err)
		}
		return
	}
	ips := make([]string, 0, len(st.TailscaleIPs))
	for _, ip := range st.TailscaleIPs {
		ips = append(ips, ip.String())
	}
	dnsName := ""
	if st.Self != nil {
		dnsName = strings.TrimSuffix(st.Self.DNSName, ".")
	}
	inst.mu.Lock()
	inst.snapshot.State = st.BackendState
	inst.snapshot.AuthURL = st.AuthURL
	inst.snapshot.DNSName = dnsName
	inst.snapshot.IPs = ips
	inst.mu.Unlock()
}

func (inst *instance) prewarmCert(lc *local.Client, dnsName string) error {
	ctx, cancel := context.WithTimeout(inst.ctx, 2*time.Minute)
	defer cancel()
	_, _, err := lc.CertPair(ctx, dnsName)
	return err
}

func (inst *instance) serve(ln net.Listener) {
	srv := &http.Server{
		Handler:           proxyHandler(inst.upstreamPort, inst.internalTok),
		ReadHeaderTimeout: 30 * time.Second,
	}
	inst.mu.Lock()
	inst.httpSrv = srv
	inst.listener = ln
	inst.mu.Unlock()
	go func() {
		err := srv.Serve(ln)
		if err != nil && !errors.Is(err, http.ErrServerClosed) && inst.ctx.Err() == nil {
			inst.setError(fmt.Errorf("serve: %w", err))
			inst.mu.Lock()
			inst.snapshot.CertReady = false
			inst.mu.Unlock()
		}
	}()
}

// proxyHandler forwards only /mcp to the loopback upstream,
// overwriting (never trusting inbound) internal headers.
func proxyHandler(upstreamPort int, internalToken string) http.Handler {
	target := &url.URL{Scheme: "http", Host: fmt.Sprintf("127.0.0.1:%d", upstreamPort)}
	rp := &httputil.ReverseProxy{
		Rewrite: func(pr *httputil.ProxyRequest) {
			pr.SetURL(target)
			pr.Out.URL.Path = "/mcp"
			pr.Out.URL.RawPath = ""
			pr.Out.Host = target.Host
			pr.Out.Header.Set(headerToken, internalToken)
			pr.Out.Header.Set(headerRemoteAddr, pr.In.RemoteAddr)
		},
		// Flush immediately: MCP streamable HTTP may stream SSE.
		FlushInterval: -1,
		ErrorHandler: func(w http.ResponseWriter, _ *http.Request, _ error) {
			http.Error(w, "upstream unavailable", http.StatusBadGateway)
		},
	}
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/mcp" {
			http.NotFound(w, r)
			return
		}
		rp.ServeHTTP(w, r)
	})
}
