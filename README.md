# ReportSystem (Velocity)

ReportSystem is a full-featured player reporting and moderation workflow plugin for [Velocity](https://velocitypowered.com) proxy networks. It streamlines how staff capture incident reports, inspect live evidence, triage and resolve cases, and optionally integrate web views or Discord notifications, all while persisting data safely on the proxy.

## Compatibility

- **Platform**: Velocity proxy plugin (it does **not** run as a Paper/Bukkit plugin on backend servers).
- **Build target**: Velocity API `3.4.0`, Java `17+`.
- **Backend servers**: Compatible with modern backend networks including Paper/Spigot `1.21.11` (the plugin runs on the proxy and is backend-version agnostic for core features).

## Feature Highlights

- **Dynamic reporting UX** – `/report <type> <category> …` supports configurable report types/categories, automatic stacking of duplicate reports about the same player, and context-aware tab completion. When the optional report menu is enabled, `/report` with no arguments walks players through each question one at a time.
- **Live evidence capture** – chat logs are buffered for every player and appended to open reports in real time, with HTML export and web viewer support when enabled.
- **Staff consoles** – `/reports` (open queue) and `/reporthistory` (closed queue) expose pagination, filters, quick actions (claim, assign, close, reopen) and MiniMessage-powered UI components.
- **Report menus** – with ChatMenu 2.11+, `/reports` is a menu for everyone. Players see their own reports and whether staff are on it. Staff see the open ones, newest first, with a page for each to take it, punish, read the chat log and close it. `/reports claim` still goes by priority.
- **Priority scoring** – a multi-factor system ranks open reports using stack count, recency decay, severity mappings, captured evidence, assignment state, aging, and SLA breaches. `/reports debug <id>` explains the exact score breakdown.
- **Persistence & reload safety** – each report is stored atomically as YAML under the plugin data directory, allowing restarts without data loss. `/reports reload` hot-reloads config, auth settings, and command/service instances.
- **Flexible storage** – keep persistence on the filesystem or switch to the bundled MySQL backend for centralised storage across proxy instances.
- **Notifications** – staff receive in-game alerts with hover/click actions, and optional Discord webhook delivery occurs asynchronously.
- **Optional built-in web server** – serve HTML chat logs through a small HTTP server with cookie-based auth or via any external web stack.

## Getting Started

1. **Build the plugin**
   ```bash
   mvn -DskipTests package
   ```
   The shaded jar is written to `target/reportsystem-<version>.jar`.

2. **Install**
   - Copy the jar into your Velocity proxy’s `plugins/` directory.
   - Start (or restart) Velocity to let the plugin generate its data folder (`plugins/ReportSystem/`).

3. **Configure**
   - Edit `plugins/ReportSystem/config.yml`. The defaults in `src/main/resources/config.yml` document every setting.
   - If you plan to serve chat logs on `http://localhost:8085`, enable the HTTP server and set:
     ```yaml
     http-server:
       enabled: true
       external-base-url: "http://localhost:8085"
       bind: "127.0.0.1"
       port: 8085
       base-path: "/"
     ```
     Staff can generate login codes via `/reports auth` if auth is enabled.
   - Customize the `/reports` quick-action buttons (the row beneath the open report list) through the `reports-actions` array. Each entry supports `command`, `label`/`label-key`, `hover`/`hover-key`, and a MiniMessage `color` tag:
     ```yaml
     reports-actions:
       - command: "/reports claim"
         label-key: "button-claim-highest"
         hover-key: "tip-claim-highest"
         color: "<green>"
     ```
     You can reorder, remove, or add buttons as needed.
   - Toggle the interactive report menu via the `report-menu` block. Set `enabled: true` to let `/report` open the chat-driven menu (players can still submit the full command manually). Adjust `cancel-keyword` and the `messages.report-menu-*` entries to localise the prompts. Set `dialog: true` as well to open `/report` as menu screens instead, drawn by ChatMenu 2.11+ (needed on every backend and on the proxy). `/report <player>` then opens the screen for that player. Its text is under `messages.report-screen-*`.
   - Every chat message emitted by the plugin (errors, usage text, notifications, pagination banners, join summaries, etc.) is driven by the `messages:` block. Update entries such as `reports-notify-summary`, `reports-claimed-entry`, `usage-reports-*`, or `summary-*` to restyle output and change colours.
   - Choose where reports are persisted via the `storage` block. Two backends ship with the plugin:
     * `filesystem` (default) writes one YAML file per report under `plugins/ReportSystem/reports/`.
     * `mysql` stores the same YAML payload inside a MySQL table, which is created automatically on startup. Example configuration:
       ```yaml
       storage:
         mode: mysql
         mysql:
           host: "127.0.0.1"
           port: 3306
           database: "reportsystem"
           username: "reports"
           password: "sup3rsecret"
           params: "?useSSL=false&characterEncoding=utf8"
           table: "rs_reports"
       ```
       Switching between backends requires migrating existing data manually (copy the YAML payloads into the database or vice versa) before toggling the `mode`.

4. **Permissions** (Velocity-style strings)
   - `reportsystem.reports` – access `/reports`, `/reporthistory`, bypass cooldown, and request auth codes.
   - `reportsystem.notify` – receive in-game notifications when new reports arrive or when reloads occur.
   - `reportsystem.forceclaim` – override another staff member’s claim via `/reports claim <id>`.
   - `reportsystem.admin` – perform `/reports reload`, `/reports logoutall` (revoke your own web sessions), and bypass force-claim restrictions.

5. **Use the commands**
   - Players: `/report <type> <category> [<target>] <reason…>` (configured types appear in tab completion). When the report menu is enabled, running `/report` with no arguments opens the guided chat prompts instead. The plugin enforces a configurable cooldown for non-staff.
   - Staff queue: `/reports` with subcommands `claim`, `assign`, `unassign`, `close`, `chat`, `view`, `search`, `debug`, `reload`, `auth`, `logoutall`, plus filters like `/reports <type> [category]`. `search ... closed|all` entries link to `/reporthistory view <id>` for closed reports.
   - `assign`, `unassign`, `assigntome`, `unassignme`, and `close` act on open reports only.
   - History: `/reporthistory` with analogous subcommands `page`, `view`, `chat`, `reopen`.

## Priority Scoring System

Enable or disable factors in `config.yml` under the `priority` section. Each factor contributes `weight × value` to the final score:

| Factor            | Value Definition                                                                                                    |
|-------------------|----------------------------------------------------------------------------------------------------------------------|
| `use-count`       | Number of stacked reports (minimum 1).                                                                               |
| `use-recency`     | Exponential decay (`exp(-age / tau-ms)`), using the latest update time.                                             |
| `use-severity`    | Looks up `severity-by-key` entries keyed by `type/category` (defaults to 1 if unset).                                |
| `use-evidence`    | Normalised chat evidence (`min(1, chat_lines / 10)`); zero when no captured chat exists.                            |
| `use-unassigned`  | Adds the weight if the report has no assignee.                                                                       |
| `use-aging`       | `log1p(age minutes)` for broad escalation over time.                                                                 |
| `use-sla-breach`  | Compares age against configured `sla-minutes` per type/category and scales up to 1 once the threshold is doubled.    |

Run `/reports debug <id>` to view a breakdown showing each factor’s raw value, applied weight, contribution, and explanatory text, plus the tie-breaker used when scores tie.

## Data Storage

- Reports live in `plugins/ReportSystem/reports/<id>.yml`.
- HTML exports (if enabled) are written under `plugins/ReportSystem/<html-export-dir>/<id>/index.html`.
- The plugin keeps an in-memory cache of reports and chat logs, refreshing from disk on startup and saving atomically after every change.

## Web & Authentication

- **HTML exporter** – `/reports chat <id>` automatically exports to HTML when the HTTP server is enabled or when staff request the inline page.
- **HTTP server** – uses Java’s built-in `com.sun.net.httpserver` with support for authenticated sessions, cookie names, open-path exceptions, and login code issuance via `/reports auth`. When `public-base-url` or `http-server.external-base-url` is configured, MiniMessage buttons link to the appropriate public URL.
- **Auth code behavior** – login code expiry shown in chat is driven by `auth.code-ttl-seconds` from `config.yml`. On the login page, if a Minecraft name is entered, it must match the issued code owner.
- **Session security** – session ids are signed with HMAC-SHA256 over `auth.secret` and verified in constant time. **Set a unique random `auth.secret`** in `config.yml`; leaving it at the default `change-me` logs a warning and leaves sessions forgeable. The session cookie is marked `Secure` automatically when `http-server.external-base-url` uses `https`.

## Discord Notifications

`discord.enabled: true` triggers webhook delivery on report creation, assignment, closure, and reopen. Delivery runs asynchronously through Velocity’s scheduler to avoid blocking command execution. Configure username, avatar, and webhook URL in `config.yml`.

## Development Notes

- **Build** – `mvn package` (the project is a standard Maven module targeting Java 17).
- **Namespace** – package and plugin main class are `io.github.e1ixyz.reportsystem`.
- **Testing** – No automated tests are included; run the plugin on a Velocity test network to validate changes.
- **Code style** – MiniMessage is used for all chat output. Whenever you add new MiniMessage strings or commands, ensure tab completion mirrors the runtime arguments (see `ReportsCommand` for examples).
- **Persistence Safety** – `ReportManager` writes changes via temporary files and atomic move operations. Avoid editing report YAML directly while the proxy is live to prevent race conditions.

## Contributing

Contributions are welcome—feel free to open merge requests that improve documentation, add tests, or extend command functionality. Please run `mvn -DskipTests compile` to ensure the project still builds.

---

For questions or suggestions, open an issue on the repository or reach out to the maintainers. Happy moderating!
