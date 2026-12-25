# 车间工单系统阿里云 Linux 单机部署交接手册

适用于 `dev` 分支 `47f4b6b` 加本次车间版 1.0.1 的地址与照片改动。只用旧提交重打会遗漏本次修改。命令以 Ubuntu、systemd、MySQL 8 和 Nginx 为例。

**目标入口**　管理页 `https://139.224.192.173/`，App `https://139.224.192.173/api/`。入口需完成部署后再验收。截图中旧包位于 `/root/opt/module/`，先核实运行进程和启动方式，不直接覆盖或并行启动两份服务。

**只构建一个后端 JAR，只启动一个 `gig-hub.service`。** 在仓库根目录执行 Maven 构建时，[根 pom.xml](../pom.xml) 把 `app/server/src/main/java` 和 `src/main/java` 一起编译。入口为 [GigHubApplication](../src/main/java/com/scxd/gig/GigHubApplication.java)。两个端共享登录、工单、附件、会话和数据库。停止这个服务会同时影响两端和车间定时提醒。

| 部分 | 代码与交付物 | 运行位置 |
|---|---|---|
| 管理后台后端、共用接口 | `src/main/java`，打入 `gig-hub-system-1.0-SNAPSHOT.jar` | ECS 的 Java 21 进程，监听 `127.0.0.1:8077` |
| App 专用后端 | `app/server`，已包含在上面的 JAR 中 | 同一个进程、同一个端口，不再启动第二份 |
| 管理后台网页 | `web` 构建为 `web/dist/` | Nginx 提供静态文件。只交付后端可跳过静态站点步骤 |
| 安卓客户端 | `app/app` 构建为 APK | 安装在手机，服务器无需 Android Studio、模拟器或 Gradle |

## 139 服务器现场记录与首次升级顺序

2026 年 12 月 13 日经阿里云 Workbench 和 ECS 控制台只读核对。以下是当时状态，部署前需要再次确认。未上传、替换、停服或改数据库。

| 核对项 | 现场结果 | 首次升级怎么处理 |
|---|---|---|
| 资源 | Ubuntu 26.04.1 LTS，x86_64，2 核，内存 3.5 GiB，当时可用 1.8 GiB。根盘约余 233 GiB。公网带宽 1 Mbps，时区上海，时钟已同步 | 本地编译。上线前测试多人并发看图、内存和出网速度。未发现 `/data`，先确认照片持久化位置和异机备份 |
| 老后端 | OpenJDK 21，`/root/opt/module/gig-hub-system-1.0-SNAPSHOT.jar` 占用 8077，运行在 root 登录会话，`gig-hub.service` 不存在 | 记录原启动参数的保存位置和回退方式，勿在群聊贴含密码的参数。维护窗口内重新辨认进程，优雅停旧再启新，禁止按历史 PID 杀进程 |
| 老网页 | Nginx 1.28.3 的 `/etc/nginx/nginx.conf` 直接定义了 80 站点。根目录 `/var/www/html/dist`，`/api/` 通过 `gig_backend` 转到 `127.0.0.1:8077`，上传上限 30m | 保留原网页与配置备份。第 8 节为新 HTTPS 站点使用新目录。原配置加载 `conf.d/*.conf`，未见加载 `sites-enabled`。HTTPS 验收后收口原 HTTP 业务入口 |
| 数据服务 | MySQL、`redis.service` 和 Nginx 都在运行并已启用自启。Redis 7.0.15 来自 `/usr/local/redis/bin/` | 复用现有服务。未登录数据库或 Redis，未核实库表、账号、权限和证书，需按第 4、6 节核对。不要重装或清空 |
| 网络 | 443 没有监听，也未见安全组放行。3306、6379 监听全部 IPv4 接口，安全组允许任意 IPv4。22、3389 也有全网入方向规则 | 先保留获准的维护、开发访问通道，再限制来源、移除不需要的规则并轮换已暴露口令。防火墙和外网实际连通性未验证。参阅[阿里云安全组建议](https://www.alibabacloud.com/help/zh/ecs/user-guide/security-groups-for-different-use-cases) |
| MinIO | 未发现运行进程、`minio.service` 或 9000、9001 监听。`/usr/local/bin/minio` 无执行位，大小 约 50 MiB，`file` 报 `too large section header offset`，疑似下载截断 | 不直接赋执行权限或启动。核对来源、许可、官方摘要及版本，取得完整可信的发行包后按第 5 节配置。旧照片按原对象键迁移并抽查 |

1. 先备份旧 JAR、启动配置、Nginx、网页和开发数据库，核实可恢复性。确保 SSH 管理、IDEA 联调和数据库管理有替代通道后收紧安全组。不要向公网开放 Redis 或 MySQL。
2. 核验私有存储，确定桶、旧照片去留和迁移方式。准备 IP 证书及自动续期，为使用方配置可达的 443。不要把 HTTP 登录作为备用办法。
3. 校验本次交付的 `服务端/SHA256SUMS`，只上传同目录的 JAR、Web 压缩包及清单。按第 6 节填写外部配置和密钥，核对同机 MySQL TLS 信任链。先关调度。
4. 经批准在维护窗口按第 7、8 节切换。检查登录、权限、跨端看图和大图下载，再由唯一实例接管调度。任一步失败先回退。旧版没有第 10 节的 `current` 链接，初次回退应恢复备份的 Nginx 配置、原网页目录与原启动方式。
5. 先用一台测试手机安装签名包，实际走完登录、拍照、上传和 Web 回看，确认旧图和待办，再通过蓝牙分发给工人。首次安装前备份签名及密码。

**已经按本手册安装过，只想启动后端**　在 ECS 执行以下三条命令。若提示 `Unit gig-hub.service not found`，先核实原服务名和进程，再按首次部署步骤安装。

```bash
sudo systemctl start gig-hub
sudo systemctl status gig-hub --no-pager
sudo journalctl -u gig-hub -n 80 --no-pager
```

**首次部署顺序**　[首次部署准备](#1-首次部署前的替换清单) → [打包上传](#2-在构建机打包并上传) → [准备服务器](#3-准备-linux-目录和依赖) → [数据库](#4-接入-mysql) → [照片](#5-准备照片存储) → [配置](#6-配置-spring-boot) → [启动](#7-安装并启动唯一的后端服务) → [网关](#8-配置-nginx-和-https) → [两端验收](#9-验证两个后端入口和客户端)。日后直接看 [日常操作与回滚](#10-日常操作发版和回滚) 和 [排错表](#11-常见故障)。

## 1. 首次部署前的替换清单

| 要确认的值 | 在哪里改 | 本手册使用的示例或检查要求 |
|---|---|---|
| ECS 与 SSH 账号 | 上传命令的 `HOST` | `deploy@139.224.192.173`，换成实际有 sudo 权限的账号和受控地址。不要仅凭开发数据库 IP 判断部署目标 |
| 业务 IP 和证书 | Nginx 站点、车间版编译配置 | `139.224.192.173`，证书须受手机和电脑信任，SAN 中必须包含该 IP |
| 照片 | `storage.minio.endpoint` | 同机 `http://127.0.0.1:9000`，仅 Spring 访问，私有桶须预建 |
| MySQL | `/etc/gig-hub/server.yml` 的 `spring.datasource` | 当前唯一开发库为 `workshop`，备份后经授权联调。正式投产须另行确认库、数据及账号 |
| Redis | 同文件的 `spring.data.redis` | 同机示例 `127.0.0.1:6379`，核对账号、认证、库号和持久化策略 |
| 照片文件 | 数据盘、私有桶、`storage.minio` | 例 `/data/gig-hub/objects`、桶 `gig-hub-prod`。当前代码没有直接写普通目录的模式 |
| 口令和访问密钥 | `/etc/gig-hub/secrets/` | 由运维现场注入第 6 节列出的五个值。不能粘贴进仓库、工单或命令历史 |
| 监听及调度 | `server.address`、`server.port`、`gig.workflow.scheduling-enabled` | Java 默认用 8077。若修改端口，同时修改 Nginx 和检查命令。每套数据库指定一台调度实例 |
| 安装位置 | systemd 的 `ExecStart` 和 Nginx 的 `root` | 核对 Java 21 路径、两个 `current` 链接、证书和数据盘挂载点 |

**上线前必须先处理的三件事**

1. 确认这次是联调还是正式生产。生产使用隔离的数据库、Redis、桶和账号。对接已有开发库会读写演练数据并触发到期提醒。确认备份、还原方案、维护窗口及负责人后才切换。
2. [application.yml](../src/main/resources/application.yml) 当前有遗留的数据源明文和两条独立的 `/**` 通配规则。部分接口有优先匹配，其他接口存在越过预期鉴权的风险。第 2 节从构建副本剔除这些内容，第 6 节再明确配置两组名单。正式上线前轮换已暴露口令，停用演示账号，清理可访问的旧制品。仅在运行时覆盖无法清除 Git 历史和旧 JAR 中的内容。
3. 按[阿里云 ECS 安全组规则](https://www.alibabacloud.com/help/en/ecs/user-guide/security-group-rules)限制来源。联调先仅对办公网或 VPN 开放 HTTPS 443，SSH 仅对管理来源开放。不要对公网放开 3306、6379、8077、9000、9001。修改现有规则前确认 SSH 管理通道和原有数据库访问路径。手机使用移动网络时也需有受控的访问路径。

## 2. 在构建机打包并上传

在开发机或独立构建机上使用 Bash、Git、JDK 21、Maven 3.9、tar、unzip 和 OpenSSH 客户端。构建网页时还需要 Node.js/npm。以下命令只打包已提交的文件。不要在带生产数据源环境变量的会话中打包。

### 2.1 固定版本并生成独立构建副本

在仓库根目录开一个专用 Bash 会话。若从远端取代码，先在独立目录 `git clone --branch dev --single-branch <仓库地址>`，切到批准发布的提交。以下各段沿用同一会话。先确认 `git log` 显示的版本正确。

```bash
git status --short --branch
git log -1 --oneline
java -version
mvn -version
node --version
npm --version
```

请先核对本次修改已纳入目标版本。以下步骤只处理已提交版本的临时副本，保留原工作区。本版的 `seed-super-admin.sql` 含演示账号初始化逻辑，移出打包目录。升级项目版本后，先核对 YAML 的键名和缩进，不能把本段当作通用的密钥清理工具。

```bash
set -euo pipefail
umask 077
REV="$(git rev-parse --verify 'HEAD^{commit}')"
REL="$(git rev-parse --short "$REV")-$(date +%Y%m%d%H%M%S)"
BUILD="$(mktemp -d)"
echo "REL=$REL"
echo "BUILD=$BUILD"
CFG=src/main/resources/application.yml
ENDPOINTS=src/main/resources/gig-endpoints.properties
git archive "$REV" pom.xml src app/server web ":!$CFG" ':!src/main/resources/db/seed-super-admin.sql' | tar -xf - -C "$BUILD"
git show "$REV:$CFG" | sed -e '/^    username:/d' -e '/^    password:/d' -e '/^      - \/\*\*[[:space:]]*$/d' \
    -e '/^  port: 8077$/i\
  address: 127.0.0.1
'   -e 's/allowPublicKeyRetrieval=true\&useSSL=false\&serverTimezone=UTC/serverTimezone=UTC\&useSSL=true\&requireSSL=true\&verifyServerCertificate=true\&enabledTLSProtocols=TLSv1.2/' \
    -e 's/^      host: 139\.224\.192\.173$/      host: 127.0.0.1/' \
    -e 's/show-sql: true/show-sql: false/' -e 's/generate_statistics: true/generate_statistics: false/' > "$BUILD/$CFG"
cd "$BUILD"
sed -e 's/^gig\.database\.address=.*/gig.database.address=127.0.0.1:3306/' \
    -e '/^# 仅 Android Studio/d' -e '/^gig\.android\.debug-api-base-url=/d' \
    "$ENDPOINTS" > "$ENDPOINTS.release"
printf '\ngig.workflow.scheduling-enabled=false\n' >> "$ENDPOINTS.release"
mv "$ENDPOINTS.release" "$ENDPOINTS"
if grep -Eq '^[[:space:]]*(username:|password:|- /\*\*[[:space:]]*$)' "$CFG"; then
    echo '检查发版副本的凭据和通配配置后再构建'
    exit 1
fi
```

### 2.2 构建并确认两个后端都在包里

```bash
cd "$BUILD"
mvn -B -P'!macos-aarch64' clean test
mvn -B -P'!macos-aarch64' package
JAR=target/gig-hub-system-1.0-SNAPSHOT.jar
test -s "$JAR"
unzip -p "$JAR" META-INF/MANIFEST.MF | grep '^Start-Class:'
jar tf "$JAR" | grep -E '/(GigHubApplication|StatisticsController|WorkbenchController|ReportController|AttachmentController)\.class$'
cp "$JAR" gig-hub.jar
```

应看到 `BUILD SUCCESS`、入口 `com.scxd.gig.GigHubApplication` 和上述五个类。其中 `app/server/.../StatisticsController` 属于 App，`report/controller/ReportController` 属于 Web，`AttachmentController` 供两端共用。缺任何一项都先停止发布，不能改用旧包或 `.jar.original`。

### 2.3 构建管理网页并上传

完整发布按下列命令执行。若只交付两个后端，跳过括号中的 Web 构建，并将 `FILES=(gig-hub.jar web.tar.gz)` 改成 `FILES=(gig-hub.jar)`。Web 的 [生产环境文件](../web/.env.production) 已约定同域 `/api`。

```bash
cd "$BUILD"
(
  cd web
  npm ci --prefer-offline --no-fund --no-audit
  VITE_API_BASE=/api VITE_CLIENT_TYPE=WEB npm run build
  test -s dist/index.html
  chmod -R u=rwX,go=rX dist
  COPYFILE_DISABLE=1 tar -czf ../web.tar.gz -C dist .
)
FILES=(gig-hub.jar web.tar.gz)
shasum -a 256 "${FILES[@]}" > SHA256SUMS
HOST=deploy@139.224.192.173
echo "交接版本 $REV    发布目录 $REL"
ssh "$HOST" "umask 077 && mkdir -p gig-upload && mkdir gig-upload/$REL"
scp "${FILES[@]}" SHA256SUMS "$HOST:gig-upload/$REL/"
```

若用阿里云 Workbench 文件管理器手动上传，可跳过上面的 `ssh` 和 `scp`。在当前登录用户的主目录下创建 `gig-upload/139-1.0.1`，只将本次交付的 `服务端` 文件夹中的三个文件上传到此目录。后续第 7 节用 `REL=139-1.0.1`，不要覆盖旧 JAR。

在没有 `shasum` 的 Linux 构建机可用 `sha256sum "${FILES[@]}" > SHA256SUMS`。记录提交号、`REL` 和校验值。服务器只收清单内的制品和校验文件。交接完成后按内部规范清理构建副本。

## 3. 准备 Linux 目录和依赖

以下开始在 ECS 上执行。使用刚才上传制品的 SSH 账号。先查看系统、现有服务和数据盘，避免覆盖其他站点或重装已有数据库。

```bash
cat /etc/os-release
uname -m
df -h
timedatectl status
sudo ss -lntp
sudo systemctl show mysql redis minio nginx -p Id -p LoadState -p ActiveState
```

首次检查提示某个 unit 不存在时，先确认是否用容器、远端服务或不同的服务名。Ubuntu 缺少组件时按需安装。已有可用 Redis 时跳过安装 Redis 的命令。

```bash
sudo apt-get update
sudo apt-get install -y openjdk-21-jre-headless nginx mysql-client curl ca-certificates
# 仅新机器且确认无 Redis 实例时按需安装。139 服务器跳过安装。
# sudo apt-get install -y redis-server
/usr/bin/java -version
id gig-hub || sudo useradd --system --user-group --home-dir /var/lib/gig-hub --shell /usr/sbin/nologin gig-hub
sudo install -d -m 0750 -o root -g gig-hub /opt/gig-hub /opt/gig-hub/releases /etc/gig-hub /etc/gig-hub/secrets
sudo install -d -m 0750 -o gig-hub -g gig-hub /var/lib/gig-hub
sudo install -d -m 0755 -o root -g root /var/www/gig-hub /var/www/gig-hub/releases
```

- 若系统默认 Java 供其他应用使用，单独安装 Java 21，在第 7 节写它的绝对路径。无需在 ECS 上安装 Maven、Node.js 或 Android SDK。
- 139 服务器使用 `redis.service`，以该服务实际配置为准，核对监听地址、认证和持久化。新机器使用发行版软件包时按实际 unit 名启动。若已经运行，需在批准的窗口应用配置变更，`enable --now` 不会自动重启运行中的服务。用 `redis-cli -h 127.0.0.1 -p 6379 --askpass PING` 交互输入口令，期待 `PONG`。使用 ACL 用户时补充 `--user 用户名`。Spring Session 使用 `kbm:session` 和 1 小时会话，导出任务也依赖 Redis。不要清空共享实例。若启动提示 Redis 通知配置权限不足，交 Redis 管理员核查会话事件配置与应用账号权限。
- 核对主机、数据库及终端时间。业务时间使用东八区，验收时要比对派单、到岗、跨日交接和报表归属日。

## 4. 接入 MySQL

### 4.1 继续使用现有开发库

只做联调时，由 DBA 确认目标库、授权和备份。若 ECS 与 MySQL 确实同机，优先通过本机地址访问，核对数据库账号的来源限制及 TLS 证书。跨机用受控内网地址。开发联调在第 6 节使用 `workshop` 和独立的验收桶，沿用获准的授权身份。**当前开发库不执行整套初始化，不重放演示数据。**

先通过已授权的 MySQL 客户端连到目标库，执行以下只读核对。先看第一条结果，库名不符立即停下。空库只做前两条，转到 4.2。

```sql
SELECT DATABASE() AS db_name, VERSION() AS mysql_version, @@session.time_zone AS session_tz;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN ('user','role','permission','user_role','role_permission',
                     'debug_order','repair_order','purchase_order','attachment','biz_event',
                     'org_reporting_line','employee_shift_schedule','repair_assignment',
                     'repair_exception','workflow_deadline','workflow_rule')
ORDER BY table_name;

SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND ((table_name='user' AND column_name IN ('employee_no','workshop_id','client_scope'))
    OR (table_name='repair_order' AND column_name IN ('current_assignment_id','current_handler_id','escalation_level'))
    OR (table_name='purchase_order' AND column_name='current_receiver_id'));

SELECT id, name FROM permission
WHERE id IN (100219,100220,100601,100602,100603) ORDER BY id;
SELECT role_id, permission_id FROM role_permission
WHERE permission_id IN (100219,100220,100601,100602,100603)
ORDER BY role_id, permission_id;
```

以上只抽查关键表、列与授权，仍须跟对应版本的脚本逐项对照。若有缺项，先查升级记录，在还原副本中演练，再按差异安排升级。不要把启动成功当成库结构和授权均已就绪。

### 4.2 另建正式生产库

1. DBA 先准备隔离的 MySQL 8 实例或库、应用账号与升级账号。在恢复演练中核对备份能否读回。应用运行账号只给本库业务所需权限，不沿用开发管理员。
2. 需要已审核的认证基线，含 `user`、`role`、`permission`、`user_role`、`role_permission` 的原始建表 DDL。仓库的 [schema.sql](../src/main/resources/db/schema.sql) 直接 `ALTER TABLE user`，还会添加唯一索引。**空库缺认证基线时，先向 DBA 取基线，不能直接运行该文件。** 若使用已含业务结构的完整备份，按已有库处理。
3. 仅在基线齐备且尚未安装业务表的库，按下表审阅执行。脚本在原仓库 `src/main/resources/db/`。逐份核对输出，出错即停。升级前停写、停调度，备份目标库及附件，记录恢复点。

| 顺序 | 文件 | 核对重点 |
|---|---|---|
| 1 | `schema.sql` | 组织、账号扩展、调试、维修、采购、附件、流水等结构。禁止在已有结构上整份重跑 |
| 2 | `seed-rbac.sql` | 基础角色与 URI 权限。核实对应 ID 和既有授权，不会自动创建可用管理员 |
| 3 | `upgrade-repair-workflow.sql` | 排班、协作、时限、责任人。包含旧工单回填和状态变更，需专门核对在办单 |
| 4 | `upgrade-workflow-management.sql` | 车间规则及领导管理权限 100219、100220 |
| 5 | `upgrade-reports.sql` | 报表和导出权限 100601–100603。按超级管理员、主任、维修主管分配 |

初始管理员由企业授权流程建立，**禁止在生产执行 `seed-super-admin.sql`**。确认管理员能维护组织、岗位和可用端，再安排车间排班与逐级汇报关系。生产库没有演练单是正常情况。

## 5. 准备照片存储

**无需另购阿里云 OSS。** 当前 [StorageConfig](../src/main/java/com/scxd/gig/storage/config/StorageConfig.java) 只有 MinIO 和禁用两种实现，禁用时上传与下载报错。不能把 `endpoint` 填成目录，也没有 `storage.type=local` 开关。照片缺失会阻断调试送检、维修报验等操作。

### 5.1 同机部署或复用已维护的服务

- 已有经批准的 MinIO 服务时，核对版本、持久化目录、私有桶及访问凭据，沿用原部署方式。不要在原数据目录上直接换发行版。
- 新建服务须先确认发行版、架构与许可。原 [MinIO 社区仓库](https://github.com/minio/minio#readme) 已声明停止维护，不要把 Mac 验收二进制或历史下载包直接用于生产。可按 [Ubuntu 单节点安装指南](https://docs.min.io/aistor/installation/linux/install/deploy-aistor-on-ubuntu-server/) 评估 AIStor 单机版及适用许可。该选择需要有效许可并通过本项目上传、签名和回看测试，不能只看服务是否启动。
- 以下为运维已取得并核验对应架构 `minio.deb` 的新机示例。先确认 `/data` 在持久盘上，修改服务设置前核查厂商 unit 和现有端口。

```bash
# 仅在已确认数据目录存在且位于预定持久盘时继续
test -d /data && findmnt -T /data || exit 1
sudo dpkg -i ./minio.deb
sudo install -d -o minio-user -g minio-user -m 0750 /data/gig-hub/objects
sudoedit /etc/default/minio
```

按实际安装包要求提供许可文件和独立管理凭据，限制文件读取权限，不能使用默认管理口令。对上述 AIStor 示例，在 `/etc/default/minio` 核对 `MINIO_LICENSE=/opt/minio/minio.license`、`MINIO_VOLUMES=/data/gig-hub/objects`。使用支持该选项的服务单元时设 `MINIO_OPTS="--address 127.0.0.1:9000 --console-address 127.0.0.1:9001"`，检查实际监听地址。数据盘若单独挂载，应配置服务等挂载就绪后再启动。

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now minio
sudo systemctl status minio --no-pager
curl -fsS -o /dev/null -w 'MinIO HTTP %{http_code}\n' http://127.0.0.1:9000/minio/health/live
```

运维通过内网或 SSH 隧道进入控制台，**预建私有桶**，例如 `gig-hub-prod`，为应用单独发放限定该桶的读写访问密钥。应用不会自动创建桶。不要将管理员凭据填给 Spring。手机和 Web 都通过 `/api/attachment/{attachmentNo}/content` 回看，不向公网暴露 9000、9001。原有签名接口默认 900 秒失效，失效不删除照片。照片能否持续查看取决于文件、数据库关联、访问权限和服务是否正常。

### 5.2 需要保留验收照片时

现有验收环境的对象在开发 Mac 的 `gig-app-acceptance` 桶中，云库 `attachment` 表保存工单号、对象键、阶段和轮次等信息。**只迁 MySQL 不会带走图片。** 全新生产库不要默认导入演练照片。

1. 使用原手机、原账号和原服务先同步待传照片。冻结旧端新增上传，分别备份数据库和对象。核对 `attachment.object_key` 和非空 `watermarked_key`。
2. 在能够访问源和目标且已安装 MinIO 客户端 `mc` 的获准迁移机器上，通过安全方式预先配置源、目标 `mc` 别名并核实方向。下例限定目标为新建的空桶 `gig-hub-uat`，使用相同环境的数据库与桶。保留 `attachment/...` 对象键，别直接拷贝 MinIO 内部磁盘文件。

```bash
mc ls macqa/gig-app-acceptance
mc ls ecs/gig-hub-uat
mc mirror macqa/gig-app-acceptance ecs/gig-hub-uat
mc diff macqa/gig-app-acceptance ecs/gig-hub-uat
```

3. [mc mirror](https://docs.min.io/aistor/reference/cli/mc-mirror/) 只迁当前对象，不等同全部历史版本备份。核对差异、数量、大小及抽样内容。把下一节的 `bucket` 设为实际目标桶，再用 App 和异机浏览器查看旧图。验证通过前保留源数据。

## 6. 配置 Spring Boot

本方案把运行设置放在 ECS 的 `/etc/gig-hub/server.yml`，敏感值由受限文件提供。通过 [Spring Boot 外部配置与配置树](https://docs.spring.io/spring-boot/3.5/reference/features/external-config.html) 加载，日常修改无需重新打包。不要把密钥放进 JVM 参数或 systemd 服务正文。

### 6.1 现场填入敏感值

在 `/etc/gig-hub/secrets/` 下由运维安全下发以下五个普通文件，每个文件只放实际值，不带 `KEY=`、引号或多余空格。目录内不要留编辑器备份。每个文件所有者 `root:gig-hub`，模式 `0640`。优先由密钥管理工具下发。下面的交互命令只补齐不存在或为空的文件，不打印文件内容。

| 文件名 | 内容 |
|---|---|
| `gig.db-user` | 应用专用 MySQL 用户 |
| `gig.db-password` | 该用户口令 |
| `gig.redis-password` | Redis 口令 |
| `gig.s3-access` | 应用访问指定桶的 Access Key |
| `gig.s3-secret` | 与上一项配对的 Secret Key |

```bash
sudo -v
for item in gig.db-user gig.db-password gig.redis-password gig.s3-access gig.s3-secret
do
  path="/etc/gig-hub/secrets/$item"
  if ! sudo test -s "$path"; then
    sudo install -o root -g gig-hub -m 0640 /dev/null "$path"
    sudoedit "$path"
  fi
  sudo chown root:gig-hub "$path"
  sudo chmod 0640 "$path"
  sudo -u gig-hub test -s "$path" && sudo -u gig-hub test -r "$path" || echo "未就绪 $item"
done
sudoedit /etc/gig-hub/server.yml
```

有任一项未就绪则先补齐。下面的生产示例使用尚未确认存在的独立库 `workshop_prod` 和桶 `gig-hub-prod`。仅在获准的 139 开发库联调中，把库改为 `workshop` 并填写配套私有桶，不要照抄生产示例的库名。以下 YAML 中 `${...}` 是 Spring 占位符，按原样保存。先改库名、主机、Redis 参数、端点和桶名。示例假定同机 MySQL 已开启 TLS，签发证书的 CA 已纳入该 Java 21 的信任链。

```yaml
server:
  address: 127.0.0.1
  port: 8077
  servlet:
    session:
      timeout: 1h

spring:
  config:
    import: "configtree:/etc/gig-hub/secrets/"
  datasource:
    url: "jdbc:mysql://127.0.0.1:3306/workshop_prod?serverTimezone=UTC&useSSL=true&requireSSL=true&verifyServerCertificate=true&enabledTLSProtocols=TLSv1.2"
    username: "${gig.db-user}"
    password: "${gig.db-password}"
  data:
    redis:
      host: 127.0.0.1
      port: 6379
      database: 0
      password: "${gig.redis-password}"
  jpa:
    show-sql: false
    hibernate:
      ddl-auto: none
    properties:
      hibernate:
        generate_statistics: false
  sql:
    init:
      mode: never

storage:
  minio:
    enabled: true
    endpoint: "http://127.0.0.1:9000"
    bucket: "gig-hub-prod"
    access-key: "${gig.s3-access}"
    secret-key: "${gig.s3-secret}"
    presign-expiry-seconds: 900

security:
  permit:
    public-uris:
      - /error
    authenticated-uris:
      - /login
      - /user/me

gig:
  workflow:
    scheduling-enabled: false
    scan-delay-ms: 15000
```

```bash
sudo chown root:gig-hub /etc/gig-hub/server.yml
sudo chmod 0640 /etc/gig-hub/server.yml
sudo -u gig-hub test -r /etc/gig-hub/server.yml
```

### 6.2 哪些设置容易改错

- **数据库**　这里的完整 `spring.datasource.url` 覆盖 [gig-endpoints.properties](../src/main/resources/gig-endpoints.properties) 的默认拼接地址。开发库名为 `workshop`，示例的 `workshop_prod` 需要 DBA 预先建好。检查 unit 是否还有更高优先级的 `SPRING_DATASOURCE_URL` 或启动参数。不要把真实连接串打印到交接记录。
- **数据库 TLS**　项目打入 Connector/J **8.0.11**。按 [MySQL 官方说明](https://dev.mysql.com/doc/connector-j/en/connector-j-reference-using-ssl.html)，此版不能只靠 `sslMode=REQUIRED`。示例使用旧驱动支持的参数，须核对 CA、证书、主机和协商协议。若要求严格验证远端主机身份，应先评估升级驱动并单独测试。遇到证书或公钥错误，先核对连接与信任链，不通过关闭 TLS 绕开。
- **Redis**　若使用具名 ACL 用户，在 `spring.data.redis` 增加 `username`。不能用开发 Redis 的同一库承载生产会话。按实际认证模式填写配置。
- **照片**　仓库默认 `MINIO_ENABLED=false`。本示例在外部 YAML 直接设置 `storage.minio.enabled=true`，以这里的 `endpoint`、`bucket` 和密钥为准。同机存储地址不加 `/api/`，也不填 9001。
- **访问控制**　两个 URI 集合必须完整覆盖，不能加 `/**`。登录由认证过滤器处理，`/user/me` 需要登录，其他业务由专用规则和 RBAC 判断。见 [HttpSecurityConfig](../src/main/java/com/scxd/gig/security/config/HttpSecurityConfig.java)。如遇 403 先检查授权和 URI 种子。
- **调度**　上例首次部署时先关调度，防止刚接入共享库就补扫到期工单。停止旧实例的调度后，必须按第 9 节在唯一接管实例改为 `true` 并重启。全部关闭会导致提醒、自动交接和逐级上报停摆。服务恢复后会检查已到期任务。

## 7. 安装并启动唯一的后端服务

### 7.1 校验制品，记录原版本

在 ECS 的专用 Bash 会话中，将 `REL` 替换为第 2 节构建时输出的完整目录名。第 7、8 节沿用这些变量。换终端后需重新赋值。

```bash
set -euo pipefail
REL=替换为构建机输出的REL
SRC="$HOME/gig-upload/$REL"
APP=/opt/gig-hub
WEB=/var/www/gig-hub
cd "$SRC"
sha256sum -c SHA256SUMS
test -s gig-hub.jar
sudo readlink "$APP/current" || echo '首次安装或后端链接不存在'
sudo readlink "$WEB/current" || echo '首次安装或网页链接不存在'
```

清单中每项须显示 `OK`。确认 `gig-hub.jar` 以及本次部署涉及的 `web.tar.gz` 均在清单内，再与发布人提供的摘要比对。升级时记录两个旧链接的完整目标和配置备份编号。若出现预期外的目录、断链或同名版本，先停止并核实。新版本使用新目录，旧版先保留。

```bash
sudo mkdir "$APP/releases/$REL"
sudo chown root:gig-hub "$APP/releases/$REL"
sudo chmod 0750 "$APP/releases/$REL"
sudo install -m 0640 -o root -g gig-hub "$SRC/gig-hub.jar" "$APP/releases/$REL/gig-hub.jar"
sudo ln -sfnT "$APP/releases/$REL" "$APP/current"
sudo -u gig-hub test -r "$APP/current/gig-hub.jar"
```

### 7.2 首次创建 systemd 单元

运行 `sudoedit /etc/systemd/system/gig-hub.service`。将下面内容写入文件。若现有应用由其他服务管理，先确认旧启动方式并安排停机，避免端口冲突和重复调度。

```ini
[Unit]
Description=Gig Hub Web and Android API
Wants=network-online.target
After=network-online.target mysql.service redis.service minio.service

[Service]
Type=simple
User=gig-hub
Group=gig-hub
WorkingDirectory=/var/lib/gig-hub
Environment=SPRING_CONFIG_ADDITIONAL_LOCATION=file:/etc/gig-hub/server.yml
ExecStart=/usr/bin/java -Duser.timezone=Asia/Shanghai -jar /opt/gig-hub/current/gig-hub.jar
Restart=on-failure
RestartSec=10
TimeoutStopSec=60
UMask=0027
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
```

`After` 只控制顺序。启动前仍要确认数据库、Redis 和对象存储已可连接。外部配置路径没有 `optional:` 前缀，漏放文件时应修复配置，不能删掉这个参数让应用带包内默认值运行。

### 7.3 一次启动 App 后端和管理后台后端

```bash
sudo systemd-analyze verify /etc/systemd/system/gig-hub.service
sudo systemctl daemon-reload
sudo systemctl enable gig-hub
sudo systemctl restart gig-hub
sudo systemctl status gig-hub --no-pager
sudo journalctl -u gig-hub -n 100 --no-pager
```

第一次用 `restart` 也能启动。等日志出现 `Started GigHubApplication`、端口为 8077 且进程稳定，再检查下面四个匿名请求。**四项预期均为 HTTP 401**。后端未集成 Actuator，不使用 `/actuator/health` 或 Swagger 作为本项目上线判据。

```bash
curl -sS -o /dev/null -w 'Web user  %{http_code}\n' http://127.0.0.1:8077/user/me
curl -sS -o /dev/null -w 'Web report  %{http_code}\n' http://127.0.0.1:8077/reports/workshops
curl -sS -o /dev/null -w 'App  %{http_code}\n' -H 'X-Client-Type: APP' http://127.0.0.1:8077/app/statistics/debug
curl -sS -o /dev/null -w 'Photo  %{http_code}\n' http://127.0.0.1:8077/attachment/list
```

401 只说明匿名请求被拦截。还要做第 9 节的真实登录与授权核对。未通过前不要开放外部流量。**不要再执行第二次 `java -jar`，也不需要到 `app/server` 里启动 Gradle。**

## 8. 配置 Nginx 和 HTTPS

### 8.1 管理网页

包含 `web.tar.gz` 的完整发布执行以下命令。只更新后端时保留原网页。若新机仅提供 API，则跳过解包，在下一节业务站点删去 `root` 和 `index`，改用 `location / { return 404; }`，保留 `location /api/`。

```bash
test -s "$SRC/web.tar.gz"
mkdir "$SRC/web-unpacked"
tar -xzf "$SRC/web.tar.gz" -C "$SRC/web-unpacked"
test -s "$SRC/web-unpacked/index.html"
sudo mkdir "$WEB/releases/$REL"
sudo cp -R "$SRC/web-unpacked/." "$WEB/releases/$REL/"
sudo chown -R root:root "$WEB/releases/$REL"
sudo chmod -R u=rwX,go=rX "$WEB/releases/$REL"
sudo ln -sfnT "$WEB/releases/$REL" "$WEB/current"
```

### 8.2 单个公网 IP 和 HTTPS

为 `139.224.192.173` 配置受系统信任的 IP 证书，不能用只包含域名的证书或要求员工忽略证书错误。按证书签发机构要求配置自动续期、校验后重新加载 Nginx 并监控到期时间。使用 IP 直连时核对无 SNI 访问返回的默认证书。以下示例按独占 443 端口编写，已有站点应先排查冲突。139 服务器用 `sudoedit /etc/nginx/conf.d/gig-hub-https.conf`，证书和私钥路径须改为实际路径。可按 [Let’s Encrypt 的 IP 证书说明](https://letsencrypt.org/2026/03/11/shorter-certs-certbot) 申请。其短期证书仅有效 160 小时，配置续期和自动加载后应实际演练。

```nginx
server {
    listen 443 ssl default_server;
    server_name 139.224.192.173;
    ssl_certificate     /etc/nginx/tls/workshop/fullchain.pem;
    ssl_certificate_key /etc/nginx/tls/workshop/privkey.pem;

    root /var/www/gig-hub/current;
    index index.html;
    client_max_body_size 25m;

    location /api/ {
        proxy_pass http://127.0.0.1:8077/;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header Authorization $http_authorization;
        proxy_set_header X-Client-Type $http_x_client_type;
        proxy_pass_header Authorization;
    }

    location / {
        try_files $uri $uri/ /index.html;
    }
}
```

- 业务站点 `proxy_pass` 最后的 `/` 用于剥掉 `/api/`。例如 `/api/login` 到 Java 是 `/login`，`/api/app/statistics/debug` 到 Java 是 `/app/statistics/debug`。不要再给 Spring 配 `/api` 上下文。详见 [Nginx 反向代理路径规则](https://nginx.org/en/docs/http/ngx_http_proxy_module.html#proxy_pass)。
- Web [附件组件](../web/src/components/AttachmentGallery.vue) 与 App 都通过携带会话的接口读取照片。禁止把 `/api/attachment/` 直接转给 MinIO。检查代理没有缓存带会话的私有文件。
- Spring 限制单文件 20 MB、整个上传请求 25 MB。若对象迁移走同一代理，先核对迁移对象的单次请求大小。日志转发平台也不要记录签名参数、登录响应头或密码。

139 主机使用主配置已加载的 `conf.d/*.conf`，不要再给 `sites-enabled` 建链接。保持原 HTTP 站点只到切换准备完成，验收后将 HTTP 业务流量重定向到相同 IP 的 HTTPS，并按签发方案保留证书验证路径。

```bash
sudo nginx -t && sudo systemctl reload nginx
```

## 9. 验证两个后端入口和客户端

### 9.1 用实际 IP 验证

部署后，从获准的用户网络执行，不要跳过证书校验。存储存活检查只在 ECS 内按第 5 节执行。

```bash
SITE=https://139.224.192.173
curl -sS -o /dev/null -w 'Web page  %{http_code}\n' "$SITE/"
curl -sS -o /dev/null -w 'Web API  %{http_code}\n' -H 'X-Client-Type: WEB' "$SITE/api/user/me"
curl -sS -o /dev/null -w 'App API  %{http_code}\n' -H 'X-Client-Type: APP' "$SITE/api/app/statistics/debug"
curl -sS -o /dev/null -w 'Factory  %{http_code}\n' "$SITE/api/factory"
curl -sS -o /dev/null -w 'Attachment  %{http_code}\n' "$SITE/api/attachment/list"
```

完整站点首页预期 200，纯 API 站点按上文预期 404。后四个匿名业务接口均应为 401。在 ECS 本机验证对象存储存活，预期 200，之后仍需实际上传和回看验证。

### 9.2 让安卓端和 Web 都连到该服务

| 端 | 操作 | 成功标志 |
|---|---|---|
| Web | 浏览器访问 `https://139.224.192.173/`，使用有 Web 权限的账号登录。打开工单并刷新子页面 | 页面正常，`POST /api/login` 成功返回 `Authorization` 响应头，此后 `GET /api/user/me` 能取得本人信息 |
| 车间版 APK | 安装已签名的正式包。只填账号和密码，登录页不显示服务器设置 | 主任能打开工作台和统计，核对相同单号、状态和时间，上传新照片并跨端重新打开 |
| 调试版 | Android Studio 运行 debug 时默认用 `http://10.0.2.2:8078/`，只供开发机联调 | 不要把调试包发给工人，签名不同不能直接覆盖 |

**重新签发车间版**　在项目根目录检查 [gig-endpoints.properties](../src/main/resources/gig-endpoints.properties) 中的 `gig.android.api-base-url`，本次为 `https://139.224.192.173/api/`。发布前递增 [versionCode](../app/app/build.gradle.kts)。`-PgigApiBase` 和 `GIG_API_BASE` 只影响调试版。服务器换 IP 须重新构建和签名。旧设备先同步待传照片并核对数据，再安排更换不同签名的验收包。

在持有签名的 Mac 上执行。本机钥匙串服务名 `com.scxd.gig.app.release`，账号及别名 `gig-hub-workshop`。使用已安装的 SDK 版本，`apksigner` 提示时交互输入钥匙串中对应的密码，不将其写入命令行或项目文件。更新时复用原签名，并与上次记录的证书 SHA-256 核对。

```bash
cd app
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
TOOLS="$HOME/Library/Android/sdk/build-tools/36.0.0"
KEY="$HOME/Library/Application Support/gig-hub-system/signing/workshop-release.p12"
APK=app/build/outputs/apk/release/app-release-unsigned.apk
OUT=app/build/outputs/apk/release/workshop-signed.apk
"$TOOLS/zipalign" -c -P 16 4 "$APK"
"$TOOLS/apksigner" sign --ks "$KEY" --ks-key-alias gig-hub-workshop --out "$OUT" "$APK"
"$TOOLS/apksigner" verify --verbose --print-certs "$OUT"
```

只分发通过验证的 `workshop-signed.apk`。签名文件、密码和混淆映射由团队分开保管，不能发给车间或上传 ECS。签名文件和密码需各自完成安全备份。参见 [Android 签名说明](https://developer.android.com/studio/publish/app-signing)。

### 9.3 交接定时任务，再放量

新派工缺班时，派工成功后立即尝试向有权协调的负责人发站内消息。即使本实例关闭定时扫描，这次核查仍会执行。暂无接收人的五分钟重查、写入失败重试和其他到期任务仍依赖调度。不要为核对一条提醒直接开启全库补扫。原单审计按实际发送结果记录，历史未发送的提醒不会凭空补记。

1. 找出使用同一库的 IDEA、Mac 验收服务和旧服务器进程。确认备份和接管窗口。停止旧调度实例，或用 `--gig.workflow.scheduling-enabled=false` 重启仍需保留的实例。不要停掉无关应用。
2. 在指定的唯一接管机将 `/etc/gig-hub/server.yml` 中 `scheduling-enabled: false` 改为 `true`，执行 `sudo systemctl restart gig-hub`。再次确认启动日志和第 7 节检查结果。默认每 15 秒扫描一次，已到期的记录可能立即触发补扫。
3. 在获准的验收环境用可追溯的测试工单验证一次班前提醒或接单催办，核对待办接收人、触发时间和条数。正式库只核对获准的记录，不为测试擅改车间规则。确认没有重复或遗漏，记录当前负责调度的主机。

### 9.4 上线签字清单

- [ ] Web 用户登录、刷新和退出正常。App 有权用户能访问 App 专用接口。两端使用同一套业务数据。
- [ ] 未登录访问受保护接口返回 401。已登录但无报表权限的普通员工对 `GET /api/reports/workshops` 返回 403。核对另一车间工单和附件不会被越权读取。不可把仅有 401 的检查当成完整授权验收。
- [ ] 用获准的测试单在 App 拍照、上传，重新进入可见。另一台电脑打开 Web 能看新图和迁移的旧图。重启应用后再看同一张图。
- [ ] 主任查询本车间统计，维修主管按权限导出维修或采购报表，确认 XLSX 可下载。核对 Redis 会话和导出任务。
- [ ] 已确认只有一份调度工作，核对班次、工单时间及上报记录。确认开机自启、磁盘监控、备份和还原演练。
- [ ] 记录提交号、制品摘要、主机、IP 或域名、库名、桶名、调度负责人、回退版本、验收人、时间和仍待验项目。交接记录不含密钥或会话值。

## 10. 日常操作、发版和回滚

### 10.1 常用命令

以下按需单条执行。只有修改 systemd 单元时需要 `daemon-reload`。改 `server.yml` 或密钥文件后重启 Java。改 Nginx 配置后先检查语法再重载。

| 操作 | 命令 |
|---|---|
| 启动两端后端 | `sudo systemctl start gig-hub` |
| 重启两端后端 | `sudo systemctl restart gig-hub` |
| 查看运行和自启 | `sudo systemctl status gig-hub --no-pager` 和 `sudo systemctl is-enabled gig-hub` |
| 跟踪后端日志 | `sudo journalctl -u gig-hub -f`，按 Ctrl+C 只退出日志查看 |
| 查近 30 分钟日志 | `sudo journalctl -u gig-hub --since '30 minutes ago' --no-pager` |
| 查看当前版本 | `sudo readlink -f /opt/gig-hub/current` 和 `sudo readlink -f /var/www/gig-hub/current` |
| 停止两端及调度 | `sudo systemctl stop gig-hub` |
| 重载网关 | `sudo nginx -t && sudo systemctl reload nginx` |

### 10.2 再次发布与回退

- **只改 Java 或 App 后端**　取批准提交，按第 2 节只构建 JAR，检查数据库和配置差异。按 7.1 切换版本并重启一次，复核 7.3 和第 9 节。不要覆盖当前有效的调度设置。
- **只改 Web 页面**　构建并校验新 `web.tar.gz`，按 8.1 换网页目录，无需重启 Java。若仅改安卓界面，发新 APK 即可。
- **同时改接口或库结构**　安排维护窗口，先确认旧程序与新结构的兼容性。停写、备份、执行批准的差异迁移，再发布同版本的后端和网页。单机重启存在短暂中断。
- **失败回退**　以下命令只用于确有旧版且已确认兼容的场景。用发布前记录的两个目录名替换示例。只回退改动的部分，纯后端部署略过 Web 相关行。配置改变时先恢复匹配的外部配置，核对调度归属。

```bash
set -euo pipefail
OLD_APP=/opt/gig-hub/releases/替换为上次后端版本
OLD_WEB=/var/www/gig-hub/releases/替换为上次网页版本
sudo test -s "$OLD_APP/gig-hub.jar"
sudo test -s "$OLD_WEB/index.html"
sudo ln -sfnT "$OLD_APP" /opt/gig-hub/current
sudo systemctl restart gig-hub
sudo systemctl status gig-hub --no-pager
# 等待 Java 就绪并复查第 7.3 节，确认后再换网页。
sudo ln -sfnT "$OLD_WEB" /var/www/gig-hub/current
```

切回代码不会撤销 SQL、已产生的工单事件和新增照片。若结构不兼容，保持停写，交 DBA 按已演练的方案处理数据与对象一致性。首次发布没有旧版本时，关闭新入口并停新服务，保留现场与备份。完成回退后复核两端、附件、会话及调度。

## 11. 常见故障

| 现象 | 先检查什么 |
|---|---|
| App 和 Web 同时报 502 | 先看 `journalctl -u gig-hub`，再看 `ss -lntp` 的 8077、Java 21 路径、配置文件权限、MySQL 和 Redis。不要另起第二个 JAR |
| 首页能开，接口返回 HTML 或 404 | 核对生产 `/api`、Nginx `location /api/` 和 `proxy_pass` 的尾斜杠。若只有 App 专用路由失败，核对 JAR 是否包含 `app/server` 的类 |
| 登录后又回到登录页 | 核对请求头 `X-Client-Type`、登录响应头和后续请求头 `Authorization`，再看 Redis、会话过期和账号的可用端 |
| 匿名业务接口返回 200，或有权用户 403 | 暂不放量。核对两个名单、外部配置路径、角色、URI 权限与车间归属。不要放开通配规则 |
| MySQL 认证或公钥错误 | 核对实际库、授权来源、CA、TLS 和驱动版本。`Public Key Retrieval is not allowed` 本身不能判定为密码错误 |
| 上传 413 或一直待同步 | 核对各层大小限制、MinIO 是否启用、桶是否存在、凭据和磁盘空间。先查服务器是否已确认，保留手机待传照片 |
| 手机能看图，电脑打不开 | 核对 Web 包版本与 `/api/attachment/编号/content`。检查会话、100402 权限、车间范围和文件类型。旧照片单独失败先核对原桶和对象键 |
| 旧图全失效，新图正常 | 核对是否只迁了数据库、指向错误桶或多套了一层目录。按原对象键找回文件，不删附件记录 |
| 提醒重复或无人收到 | 核对同库的调度数量、`scheduling-enabled`、时钟、排班和生效汇报关系，再查 `workflow_deadline` 及异常日志 |

**验收边界**　构建、单元测试和静态核对只能说明本地制品情况。证书、数据库授权、MinIO 对象迁移、跨端读图、真实手机和定时提醒必须现场逐项验证后再放行。
