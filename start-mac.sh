#!/usr/bin/env bash
# macOS 一键启动后端：检查 MySQL（必要时用 Homebrew 启动）→ 幂等执行建库/迁移 → 启动 Spring Boot。
# 用法：在 Meeting-Room-Booking-System-Backend 目录执行 ./start-mac.sh
# 可覆盖账号：DB_USERNAME=root DB_PASSWORD=1234 ./start-mac.sh
set -euo pipefail
cd "$(dirname "$0")"

JAR="target/meeting-room-booking-backend-1.0.0.jar"
DB_USER="${DB_USERNAME:-root}"
DB_PASS="${DB_PASSWORD:-1234}"
SCHEMA_DIR="../Meeting-Room-Booking-System/database"

if ! command -v java >/dev/null 2>&1; then
  echo "[错误] 未找到 java，请安装 JDK 17+（java -version 应显示 17 及以上）"; exit 1
fi
if [ ! -f "$JAR" ]; then
  echo "[错误] 未找到 $JAR，请先执行：mvn -DskipTests clean package"; exit 1
fi

# 1) MySQL 可用性：没有就尝试通过 Homebrew 拉起
if ! mysqladmin -u"$DB_USER" -p"$DB_PASS" ping >/dev/null 2>&1; then
  echo "MySQL 未运行或不可连接，尝试通过 brew services 启动…"
  if command -v brew >/dev/null 2>&1; then brew services start mysql >/dev/null 2>&1 || true; fi
  for _ in $(seq 1 30); do mysqladmin -u"$DB_USER" -p"$DB_PASS" ping >/dev/null 2>&1 && break; sleep 1; done
fi
if ! mysqladmin -u"$DB_USER" -p"$DB_PASS" ping >/dev/null 2>&1; then
  echo "[错误] MySQL 仍不可用：请先启动 MySQL 8 并确认账号密码（默认 root/1234，可用 DB_USERNAME/DB_PASSWORD 覆盖）"
  exit 1
fi

# 2) 建库与迁移（脚本均幂等，重复执行不报错、不清数据）
if [ -f "$SCHEMA_DIR/mysql-init.sql" ]; then
  echo "应用 $SCHEMA_DIR/mysql-init.sql …"
  mysql -u"$DB_USER" -p"$DB_PASS" --default-character-set=utf8mb4 < "$SCHEMA_DIR/mysql-init.sql"
  for m in "$SCHEMA_DIR"/migrations/*.sql; do
    [ -f "$m" ] || continue
    echo "应用迁移 $(basename "$m") …"
    mysql -u"$DB_USER" -p"$DB_PASS" --default-character-set=utf8mb4 < "$m"
  done
fi

# 3) 端口占用检查
if lsof -nP -iTCP:3000 -sTCP:LISTEN >/dev/null 2>&1; then
  echo "端口 3000 已被占用（后端可能已在运行）：http://127.0.0.1:3000/api/health"
  exit 1
fi

echo "--------------------------------------------"
echo "启动后端：看到 Started MeetingRoomBookingApplication 即成功"
echo "健康检查：http://127.0.0.1:3000/api/health"
echo "Ctrl+C 停止；小程序 miniprogram/config.js 的 baseUrl 需指向本机"
echo "--------------------------------------------"
exec java -jar "$JAR"
