#!/usr/bin/env bash
# 翼递 WingGo · 在 WSL Debian 内验证 deploy/nginx.conf（临时端口 + 临时根目录 + 临时上游，不修改系统 nginx）
# 用法（在 Windows 侧）：
#   wsl -d Debian -- bash /mnt/c/.../winggo/deploy/verify-nginx-wsl.sh start
#   node scripts/smoke-nginx.mjs --base http://127.0.0.1:8088
#   wsl -d Debian -- bash /mnt/c/.../winggo/deploy/verify-nginx-wsl.sh stop
# 说明：系统 nginx（80 端口，默认站点）不受影响；本脚本只启动第二个 master（独立 pid/日志，位于 /tmp/winggo-nginx-verify）。
set -uo pipefail

ROOT="${WINGGO_ROOT:-/mnt/c/Users/32049/Documents/deepseek-harness/default-workspace/winggo}"
PORT="${WINGGO_NGINX_PORT:-8088}"
# WSL2 的 NAT 网络里，WSL 内的 127.0.0.1 是 WSL 自己，不是 Windows 主机；后端跑在 Windows 8081 时，
# 临时验证默认用 WSL 默认网关（Windows 主机 IP）:8081 作为上游；可用 WINGGO_NGINX_UPSTREAM 显式覆盖。
detect_gateway() {
  local hex; hex="$(awk '$2=="00000000" {print $3}' /proc/net/route 2>/dev/null | head -1)"
  [ -n "$hex" ] || return 1
  printf '%d.%d.%d.%d' "0x${hex:6:2}" "0x${hex:4:2}" "0x${hex:2:2}" "0x${hex:0:2}"
}
UPSTREAM="${WINGGO_NGINX_UPSTREAM:-$(detect_gateway 2>/dev/null):8081}"
WORK="${WINGGO_NGINX_WORK:-/tmp/winggo-nginx-verify}"
WWW="$WORK/www"
STD_SITE="$ROOT/deploy/nginx.conf"
CMD="${1:-start}"

stop_master() {
  if [ -f "$WORK/nginx.pid" ]; then
    local pid; pid="$(cat "$WORK/nginx.pid" 2>/dev/null || true)"
    if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then kill -QUIT "$pid" 2>/dev/null || true; sleep 0.4; fi
    rm -f "$WORK/nginx.pid"
  fi
}

if [ "$CMD" = "stop" ]; then
  stop_master
  echo "[nginx-verify] 已停止临时 nginx（$WORK）"
  exit 0
fi

if ! command -v nginx >/dev/null 2>&1; then echo "[nginx-verify] 未找到 nginx，请先安装 nginx"; exit 2; fi
mkdir -p "$WORK" "$WWW/m"
rm -rf "$WWW"/* "$WORK"/*.log "$WORK"/site*.conf "$WORK"/nginx*.conf

# 部署布局与 deploy/README.md 一致：PC dist 内容 → www/，移动 dist 内容 → www/m/
cp -r "$ROOT/winggo-pc-web/dist/." "$WWW/"
cp -r "$ROOT/winggo-mobile-web/dist/." "$WWW/m/"
echo "[nginx-verify] 临时站点根：$WWW（PC $(find "$WWW" -maxdepth 1 -type f | wc -l) 文件；移动 dist $(find "$WWW/m" -type f | wc -l) 文件）"

stop_master

cat >"$WORK/nginx.conf" <<EOF
worker_processes 1;
error_log $WORK/error.log info;
pid $WORK/nginx.pid;
events { worker_connections 512; }
http {
  access_log $WORK/access.log;
  client_body_temp_path $WORK/client_body;
  proxy_temp_path $WORK/proxy_temp;
  fastcgi_temp_path $WORK/fastcgi_temp;
  uwsgi_temp_path $WORK/uwsgi_temp;
  scgi_temp_path $WORK/scgi_temp;
  include $WORK/site.conf;
}
EOF
cat >"$WORK/nginx-standard.conf" <<EOF
worker_processes 1;
error_log $WORK/error-standard.log info;
pid $WORK/nginx-standard.pid;
events { worker_connections 128; }
http {
  access_log off;
  client_body_temp_path $WORK/client_body;
  proxy_temp_path $WORK/proxy_temp;
  fastcgi_temp_path $WORK/fastcgi_temp;
  uwsgi_temp_path $WORK/uwsgi_temp;
  scgi_temp_path $WORK/scgi_temp;
  include $WORK/site-standard.conf;
}
EOF

# 1) 仓库标准配置（root /var/www/winggo/www / 上游 8080）只做语法校验，不启动。
#    WSL 当前用户非 root，nginx -t 会实际 bind 监听端口（80 无权限），因此“仅把 listen 80 换成 18080”
#    做语法校验；root 与 proxy_pass 保持标准配置原值。
sed -e "s#listen 80;#listen 18080;#" -e "s#listen \[::\]:80;#listen [::]:18080;#" "$STD_SITE" > "$WORK/site-standard.conf"
echo "[nginx-verify] (1) 标准 deploy/nginx.conf 语法校验："
if nginx -t -c "$WORK/nginx-standard.conf" 2>&1; then echo "  → 标准配置语法 OK（root /var/www/winggo/www、proxy_pass 127.0.0.1:8080 保持原值；仅 listen 80→18080 以非 root 校验）"; else echo "  → 标准配置语法 FAILED"; exit 3; fi

# 2) 临时实例：只替换 root / 监听端口 / 上游（用于 WSL 无 root 真实代理验证）
sed -e "s#root /var/www/winggo/www;#root $WWW;#" \
    -e "s#listen 80;#listen $PORT;#" \
    -e "s#listen \[::\]:80;#listen [::]:$PORT;#" \
    -e "s#proxy_pass http://127.0.0.1:8080;#proxy_pass http://$UPSTREAM;#" \
    "$STD_SITE" > "$WORK/site.conf"
echo "[nginx-verify] (2) 临时实例：listen $PORT / root $WWW / 上游 $UPSTREAM"
nginx -t -c "$WORK/nginx.conf" 2>&1 || { echo "  → 临时配置语法 FAILED"; exit 3; }
nginx -c "$WORK/nginx.conf" || { echo "  → 临时 nginx 启动失败"; cat "$WORK/error.log" 2>/dev/null; exit 4; }
sleep 0.5
if [ -f "$WORK/nginx.pid" ] && kill -0 "$(cat "$WORK/nginx.pid")" 2>/dev/null; then
  echo "[nginx-verify] 临时 nginx 已启动：pid $(cat "$WORK/nginx.pid")，http://127.0.0.1:$PORT/ （PC） + /m/（移动） + /api/（→ $UPSTREAM）"
  echo "[nginx-verify] 停止：wsl -d Debian -- bash $ROOT/deploy/verify-nginx-wsl.sh stop"
else
  echo "[nginx-verify] 临时 nginx 未运行"; cat "$WORK/error.log" 2>/dev/null | tail -20; exit 4
fi
