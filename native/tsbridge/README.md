# tsbridge — 内嵌 Tailscale 节点桥

AI 接口（MCP）的 Tailscale HTTPS 接入：Go `tailscale.com/tsnet`
用户态节点经 gomobile 绑成 `app/libs/tsbridge.aar`（arm64）。
不占系统 VPN 槽位，不需要 VpnService 权限。

API（Kotlin `com.jobeen.ime.tsbridge.Tsbridge`）：
- `start(stateDir, hostname, authKey, upstreamPort, internalToken)` 异步入网
- `status()` JSON：state/authURL/dnsName/ips/certReady/error
- `stop()` 阻塞清理（勿在主线程调用）

节点 Running 后 ListenTLS :443，反代 `/mcp` 到
`127.0.0.1:upstreamPort`，加内部令牌头与真实来源头；
Bearer Key 鉴权仍由 Kotlin 侧 McpService 做。

重建：`./build.sh`（Go 1.27.5 + gomobile + NDK 28.2.13676358）。
tailscale.com 版本钉在 go.mod。
