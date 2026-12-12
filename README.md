# 同梦桌游室 · Same Dream

在同一个桌游室里选择[同梦](games/dream/README.md)或 [Nana · 七巧记忆](games/nana/README.md)。同梦适合 2–4 人一起装修解谜，Nana 适合 2–6 人翻牌比记忆。两款游戏都支持单人体验、好友联机和外部 AI 牌友。

| [同梦 · Same Dream](games/dream/) | [Nana · 七巧记忆](games/nana/) |
| --- | --- |
| ![同梦小屋](apps/portal/dream.svg) | ![Nana 数字卡牌](apps/portal/nana.svg) |

## 在本机运行

使用 JDK 17+、Node.js 22.18+、npm 和 Python 3.9+。浏览器测试默认使用本地 Google Chrome，也可通过 `SMOKE_CHROME_PATH` 指定 Chromium 可执行文件。两款游戏各自保留 Gradle Wrapper。初次构建需要下载依赖。

```sh
npm ci
npm run build
npm run bundle
npm start
```

打开 [本地桌游室](http://127.0.0.1:4173/)。同梦和 Nana 分别使用 4174、4175 端口。可用 `PORT=5000 npm start` 一并更改三个端口。预览只监听回环地址，使用本机 Worker 和临时 SQLite 数据。结束进程后临时房间、统计和社区内容会清除，浏览器内的本地草稿会保留。仅打开 [HTML 文件](apps/portal/index.html) 时，游戏卡片使用原项目公开地址。

构建和验证均不会发布线上服务。

| 命令 | 作用 |
| --- | --- |
| `npm run build:portal` | 单独生成门户，包含旧链接和本机进度迁移入口 |
| `npm run build:nana` 或 `npm run build:dream` | 运行所选游戏的 JVM 测试，编译规则引擎和 Wasm 客户端，打包资源 |
| `npm run build -- --offline` | 在 Gradle 和 Yarn 本地缓存完整时离线构建 |
| `npm run bundle` | 用锁定版本的 Wrangler 在本地生成四份 Worker 构建产物 |
| `npm run verify` | 构建与打包完成后，运行迁移、Worker、门户和浏览器缓存测试 |
| `npm test` | 单独运行无需浏览器的 Node 测试 |

## 目录与共享方式

- [apps/portal](apps/portal/) 使用静态 HTML、系统字体和 SVG。选定游戏之后才请求对应的 WebAssembly。
- [games/dream](games/dream/) 和 [games/nana](games/nana/) 各自维护 `composeApp`、`shared-core`、`shared-protocol`、`server` 和 Worker。规则、AI、对局消息和数据库分别演进。
- [platform](platform/) 提供浏览器操作、WebSocket 帧接收与心跳、Worker 房间码和响应工具，以及共用中文字库。
- [gradle/libs.versions.toml](gradle/libs.versions.toml) 统一 Kotlin 2.1.21、Compose Multiplatform 1.9.3 和 Ktor 3.1.2。两个独立 Gradle 工程引用这份版本清单和同一份平台源码。
- [Webpack 规则](tooling/webpack/shared-assets.js)在打包时生成 Skiko 的 SHA-256 路径。[构建工具](tools/build.py)核对 JS 中的 URL、生成 preload 和缓存头，并校验两个游戏的 Skiko 一致。两款游戏分别发布应用 Wasm，共享渲染器和中文字体。
- [tests](tests/) 包含真实打包 Worker 的本地联机测试、迁移页双窗口测试和两个方向的浏览器缓存测试。后者使用压缩响应，统计服务端收到的渲染器与字体请求次数。

默认构建会将公共文件放入 `deploy/assets/public`，公共地址默认为 `https://assets.samedream.app`，可通过 `SHARED_ASSETS_ORIGIN` 改变。切换资源域名后需重建游戏。用 `npm run build:dream -- --standalone` 或 `npm run build:nana -- --standalone` 可生成包含本地渲染器和字体的独立包。跨游戏缓存测试针对默认共享模式。

### 更新中文字体

仓库已包含两款游戏当前字符集的并集，共 2,096 个码位。新增文案后，先用各游戏的裁剪脚本更新各自字体，再用 Fontconfig 和 HarfBuzz 生成并集。常规构建不需要原始大字体。

```sh
python3 tools/build_union_font.py /path/to/NotoSansSC-VF.ttf
```

工具使用字重 500，逐项验证原有字符覆盖，输出 [platform/fonts/zh.ttf](platform/fonts/zh.ttf)。这份字库覆盖现有两款游戏的字符集，未覆盖所有生僻昵称。字体来源与许可见 [Noto Sans SC](https://github.com/google/fonts/tree/main/ofl/notosanssc) 和 [OFL.txt](platform/fonts/OFL.txt)。

## 域名规划与迁移

下表描述仓库内的目标配置。推送 Git 不会发布这些域名。

| 目标 | 角色 | 部署目录 |
| --- | --- | --- |
| `samedream.app` | 门户 Worker Route，保留同梦原有 Custom Domain 作为后端 | [deploy/portal](deploy/portal/) |
| `dream.samedream.app` | 原同梦 Worker，保留房间与社区目录 | [games/dream/deploy/cloudflare-web](games/dream/deploy/cloudflare-web/) |
| `nana.samedream.app` | 原 Nana Worker | [games/nana/deploy/cloudflare-web](games/nana/deploy/cloudflare-web/) |
| `assets.samedream.app` | 可长期缓存的公开 Wasm 和字体 | [deploy/assets](deploy/assets/) |

上线时先发布公共文件并检查 MIME、跨域、压缩和长缓存。保留历史哈希文件供旧页面使用，尤其要注意全新工作区默认只有当前版本。再将同梦新旧域名同时绑定原 Worker，验证跨域建房加入、关卡目录及本机迁移。最后接入根域 Route。域名与 Cloudflare 兼容日期等配置见各自的 `cloudflare.config.ts`。同梦显式设置的 `CLOUDFLARE_DOMAIN` 或 `local.properties` 会覆盖仓库默认域名。

根域只提供门户和迁移相关文件。旧 `/api/*`、`/ws/*`、`/agent` 及其他游戏资源由原 Worker 继续处理。旧 `#/join/`、`#/level/`、`#/import?d=` 链接在门户前端转到同梦。详见[本机进度迁移](apps/portal/migrate/README.md)。撤回门户 Route 即可恢复同梦根域入口，既有 Worker 与存储保持不变。

[初始评估及本机测速](docs/assessment.md)记录了迁仓前的对照实验。[测速明细](docs/benchmarks.csv)用于比较传输量与资源到齐时间。

## Git 历史

本仓库通过两个合并提交保留了 [SameDream](https://github.com/BryanSer/SameDream) 和 [NaNa](https://github.com/BryanSer/NaNa) 的原始历史。原仓库可以继续独立读取。克隆本仓库即可取得项目源码和全部祖先提交，无需初始化子模块。

| 来源 | 导入时的 main | 导入提交 | 目录 |
| --- | --- | --- | --- |
| SameDream | [cb0ed6c](https://github.com/BryanSer/Portal/commit/cb0ed6cc02a0d0b02c4ce5465d8d2ecaf74a44ff) | e834302 | `games/dream` |
| NaNa | [e5103cb](https://github.com/BryanSer/Portal/commit/e5103cbdfed1dfea3df2c100901a7dfce5106cda) | c4429fe | `games/nana` |

运行 `python3 tools/check_history.py` 校验两条祖先链和导入时的目录树。历史提交内的文件仍在各自原来的路径。查看旧版本时可直接用 `git show cb0ed6c:README.md`。

各游戏原有署名、致谢和许可保留在 [同梦 LICENSE](games/dream/LICENSE) 与 [Nana LICENSE](games/nana/LICENSE)。
