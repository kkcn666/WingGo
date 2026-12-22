# 翼递 WingGo · 部署说明（Nginx 单 server：PC `/` + 移动 `/m/` + `/api/` 反代）

> 配置：`deploy/nginx.conf`（标准生产配置，监听 80、静态根 `/var/www/winggo/www`、上游 `127.0.0.1:8080`）
> 本机验证脚本：`deploy/verify-nginx-wsl.sh`（WSL 临时实例，不改系统 nginx） · 冒烟：`scripts/smoke-nginx.mjs`
> 验证环境：WSL Debian · nginx **1.26.3** · 2026-12-20 · 结论：**13/13 路由/缓存/MIME/反代检查通过**（详见 §4）

---

## 1. 目录布局（与配置一致，一个 root 托管两端）

```
/var/www/winggo/www/                 ← winggo-pc-web/dist 的“内容”（PC 端，根路径 /）
/var/www/winggo/www/m/               ← winggo-mobile-web/dist 的“内容”（移动 H5，/m/，Vite base=/m/）
/etc/nginx/conf.d/winggo.conf        ← 复制本仓库 deploy/nginx.conf
```

- 为什么不是 `alias`：移动端 `base=/m/` 恰好对应 `www/m/` 子目录；用同一个 `root /var/www/winggo/www` + `try_files`，避免 `alias + try_files` 的路径拼接陷阱。
- 注意复制的是 **dist 的内容**（`dist/.`），不是把 `dist` 目录本身塞进去：
  - PC：`www/index.html`、`www/assets/...`、`www/images/...`
  - 移动：`www/m/index.html`、`www/m/assets/...`、`www/m/images/...`

## 2. 构建与部署步骤（Linux / 服务器）

```bash
# 1) 构建两套前端（本机 Windows 可直接在 PowerShell 执行 npm run build；Linux 同理）
cd winggo-pc-web      && npm ci && npm run build     # -> winggo-pc-web/dist（入口 /assets/）
cd ../winggo-mobile-web && npm ci && npm run build   # -> winggo-mobile-web/dist（入口 /m/assets/）

# 2) 放置静态产物
sudo mkdir -p /var/www/winggo/www/m
sudo cp -r winggo-pc-web/dist/.     /var/www/winggo/www/
sudo cp -r winggo-mobile-web/dist/. /var/www/winggo/www/m/

# 3) 安装配置并校验/重载
sudo cp deploy/nginx.conf /etc/nginx/conf.d/winggo.conf
sudo nginx -t && sudo systemctl reload nginx
```

后端按 `README.md` 启动（默认 8080；本机演示 8081 时只需把 `deploy/nginx.conf` 中 `proxy_pass http://127.0.0.1:8080;` 这一行改成 `http://127.0.0.1:8081;`）。`server_name _;` 为默认站点，请按需改成实际域名。

## 3. 配置要点（`deploy/nginx.conf` 已实现）

| 项 | 做法 |
|---|---|
| PC 托管 `/` | `root /var/www/winggo/www`；`location / { try_files $uri $uri/ /index.html; }` → `/admin/dispatch`、`/merchant/workbench` 等 history 路由刷新不 404 |
| 移动托管 `/m/` | `location ^~ /m/ { try_files $uri $uri/ /m/index.html; }`；`/m` → 301 `/m/`（`absolute_redirect off` 返回相对 Location）；`/m/orders/18`、`/m/review/18` 深层刷新回 `/m/index.html` |
| API 反代 | `location ^~ /api/ { proxy_pass http://127.0.0.1:8080; ... }`，`proxy_pass` 不带 URI → 原样保留 `/api` 前缀（后端 `server.servlet.context-path=/api`，接口实际路径 `/api/v1/...`）；`proxy_http_version 1.1`、`Host/X-Real-IP/X-Forwarded-*`、连接超时 5s / 读写 30s；`Cache-Control: no-store` |
| 同源 | 前后端同协议/域名/端口，无 CORS；后端 `allowed-origin-patterns` 仅作开发用 |
| 缓存 | `/assets/`、`/m/assets/`（Vite 内容哈希文件）→ `Cache-Control: public, max-age=31536000, immutable`；`/images/`、`/m/images/` → `max-age=604800`；`/index.html`、`/m/index.html` → `no-cache, no-store, must-revalidate`；`/api/` → `no-store` |
| MIME | 配置内自带完整 `types {}`（html/css/js/mjs/json/svg/png/jpg/webp/avif/ico/woff/woff2/ttf/otf/wasm/mp4 等），不依赖发行版 `mime.types` 差异；`default_type application/octet-stream` |
| 压缩 | gzip level 5，≥1KB；JS/CSS/JSON/XML/SVG/字体/WASM；`gzip_vary on` |
| 404 | 缺失哈希资源（`/assets/nope.js`）`try_files ... =404`，**不**误回退到 `index.html`；未知 `/api/*` 由后端返回统一 404/10002 JSON |
| 安全 | `server_tokens off`、`X-Content-Type-Options nosniff`、`X-Frame-Options SAMEORIGIN`、`Referrer-Policy`；`client_max_body_size 2m`；不含证书私钥 |
| 上传 | 本项目无文件上传接口（菜品图为本地 SVG），无需额外上传大小配置 |

HTTPS：未在仓库内置证书；生产请另加 443 server 并 301，私钥不入库（本配置只做 80）。

## 4. 本机真实验证（WSL nginx 1.26.3，2026-12-20）

> 本机 80 端口被系统默认 nginx 占用（非 root 无法改 `/etc/nginx`），且后端演示实例跑在 **8081**（8080 被 Steam 占用）。
> 因此用 `deploy/verify-nginx-wsl.sh` 在 **临时端口 8088 + 临时根目录 `/tmp/winggo-nginx-verify/www` + 临时上游** 起第二个 nginx master 做真实代理验证；**未改动系统 nginx 与仓库标准配置**。

```powershell
# 1) 启动临时实例（脚本会：① 用标准配置做 nginx -t；② 仅替换 root/监听端口/上游后启动）
wsl -d Debian -- bash /mnt/c/.../winggo/deploy/verify-nginx-wsl.sh start
# 2) 真实 HTTP 冒烟（13 项：PC/移动 fallback、缓存、MIME、gzip、/api/ 反代、登录/me）
node scripts/smoke-nginx.mjs --base http://127.0.0.1:8088
# 3) 用完停止（系统 nginx 的 80 端口默认站点不受影响）
wsl -d Debian -- bash /mnt/c/.../winggo/deploy/verify-nginx-wsl.sh stop
```

真实结果（日志：`scripts/logs/qa-nginx-smoke.log`，JSON：`scripts/logs/nginx-smoke-result.json`）：

- **标准配置语法**：`nginx -t` 通过（root、`/var/www/winggo/www`、上游 `127.0.0.1:8080` 保持原值；因非 root 不能 bind 80，仅把 `listen 80` 临时换成 `18080` 做校验）。→ `syntax is ok / test is successful`
- **临时实例**：`listen 8088`、`root /tmp/winggo-nginx-verify/www`、上游 `172.17.176.1:8081`（WSL2 NAT 下用默认网关＝Windows 主机 IP 访问 Windows 上的 8081；脚本自动探测，也可 `WINGGO_NGINX_UPSTREAM=...` 覆盖）→ 启动成功。
- **`scripts/smoke-nginx.mjs`：13/13 PASS**：
  - `N-01~N-07`：PC `/` 200、5 条深层路由 fallback 200、入口 JS `application/javascript`+gzip+immutable+nosniff、CSS `text/css`、`/index.html` 不缓存、`/images/dish-01.svg` `image/svg+xml` 7 天缓存、缺失 `/assets/nope-qa.js` 404 不回退。
  - `N-08~N-11`：`/m` 301 `/m/`、移动 `/m/` 200 引用 `/m/assets/`、5 条移动深层路由 fallback、移动入口 JS 200+gzip+immutable、`/m/images/dish-01.svg` 与 `/m/favicon.svg` 均 `image/svg+xml`。
  - `N-12~N-13`：`GET /api/v1/health` → 200 `UP/UP/UP` 且 `no-store`；未登录 `GET /api/v1/admin/orders` → 401/20000；`GET /api/v1/no-such-route-qa` → 404/10002；`POST /api/v1/auth/login` → 200 JWT，随后带 Bearer 经 Nginx 访问 `/api/v1/auth/me` → `admin/ADMIN`。
- 此外，`scripts/smoke-ui.mjs` 的全部真实浏览器验收（PC 1440 + 移动 375、16 步）**正是通过该 8088 Nginx 实例访问生产构建**完成的，证明 SPA 路由、静态资源与 `/api/` 代理在真实浏览器中可用。

### 未验证 / 限制（如实说明）

- **标准配置原样监听 80 + 上游 8080** 未在本机真实启动（80 被系统默认站点占用需 root、8080 被占用）；只做了 `nginx -t` 语法校验。临时实例仅替换了 root、listen、上游三处，其余规则（location/缓存/MIME/gzip）与标准配置相同。
- 未在外部云主机、公网域名、HTTPS/443、HTTP/2、CDN 后验证；未做压力/大文件上传/WebSocket（本项目无相关接口）验证。
- 未验证 Windows 原生 Nginx 部署（本机仅 WSL nginx 1.26.3）。WSL2 NAT 下若 Nginx 在 WSL、后端在 Windows，必须用主机网关 IP（而非 127.0.0.1）作为上游；标准配置中的 `127.0.0.1:8080` 适用于 Nginx 与后端同机（同 Linux/同 Windows 主机）场景。
- 缓存策略未做多版本发布灰度/CDN 刷新演练；`index.html` 不缓存 + 资源带哈希是标准 SPA 做法。

## 5. 常见问题

| 现象 | 排查 |
|---|---|
| `/admin/overview` 刷新 404 | 是否缺少 PC 的 `location / { try_files ... /index.html; }`；确认 `www/index.html` 存在 |
| `/m/orders/18` 刷新 404 / 白屏 | 移动端必须用 `base=/m/` 构建（`npm run build` 已内置）；确认 `www/m/index.html` 与 `www/m/assets` 存在 |
| `/api/v1/...` 502 | 后端未启动或 `proxy_pass` 端口不对（8080 vs 8081）；`error_log` 看 `connect() failed`；WSL 场景看 §4 的网关 IP 说明 |
| `/api/...` 404 | `proxy_pass` 末尾**不能**带 `/`（否则会剥掉 `/api` 前缀）；后端 context-path 为 `/api`，接口为 `/api/v1/...` |
| 静态资源旧版本 | 确认 `/index.html` 没被 CDN/浏览器强缓存；哈希资源 immutable 正常 |
| 页面接口 CORS 报错 | 应使用同源（本 Nginx）；直接打开 4173/4174 的 Vite preview **没有** `/api` 代理，不能用于联调（请用 `npm run dev` + `VITE_API_TARGET`，或本 Nginx 部署） |
| WSL 非 root 运行 `nginx -t` 报 bind 80 Permission denied | 使用 `deploy/verify-nginx-wsl.sh`（自动只替换监听端口做校验）；生产用 root/`sudo nginx -t` |
