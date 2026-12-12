# 同梦本机进度迁移

迁移由玩家在旧根域发起，在新域核对后确认。仅传递四个已有 localStorage 键，保留旧站数据，不创建额外的持久化记录。

| 内容 | 现有键 |
| --- | --- |
| 工坊草稿 | `samedream_studio_draft_v1` |
| 自制关卡 | `samedream_my_custom_levels_v1` |
| 教程完成标记 | `samedream_tutorial_done_v1` |
| 社区关卡编辑权限 | `samedream_community_edit_keys_v1` |

## 门户接入

在门户 HTML 的 head 引入以下文件。共享核心必须先于提示脚本执行。

```html
<link rel="stylesheet" href="/migrate/notice.css">
<script defer src="/migrate/migration-core.js"></script>
<script defer src="/migrate/notice.js"></script>
```

在 main 内放置可选的提示位置。

```html
<div data-dream-migration-notice></div>
```

未指定位置时，提示会插入 main 顶部。提示脚本仅在 `https://samedream.app` 的顶层页面读取四项已知记录，且仅在存在可识别进度时显示提示。关闭提示仅影响当前页面，不写入存储。预览域、localhost 和 iframe 不会读取或迁移进度。

## 构建与路由

1. 将本目录的 `index.html`、`export.js`、`migration.css`、`notice.js`、`notice.css` 发布到门户静态目录的 `/migrate/`。
2. 将 `games/dream/composeApp/src/wasmJsMain/resources/migration-core.js` 复制到门户静态目录的 `/migrate/migration-core.js`。共享核心以游戏资源中的文件为准。
3. Compose Wasm 的资源复制会把 `migrate-receive.html`、`migration-core.js`、`migration-receiver.js` 放入同梦构建目录。将本目录的 `migration.css` 额外复制到同梦发布目录的 `/migration.css`。
4. 新域应能以 `/migrate-receive` 访问 `migrate-receive.html`。使用 Cloudflare Assets 的 HTML 自动路由即可，链接不携带查询参数或 Hash。
5. 旧域 `/migrate/` 与新域 `/migrate-receive` 之间需要保留 popup 的 opener。如部署设置了 COOP，两个迁移页面应使用 `Cross-Origin-Opener-Policy: unsafe-none`。这两页可通过响应头设置 `Content-Security-Policy` 的 `frame-ancestors 'none'`。

迁移页面的 CSP 禁止网络连接，不含分析脚本。进度通过精确指定目标 origin 的 `postMessage` 传递，每条消息同时验证 origin、窗口身份、协议和新窗口生成的随机挑战。页面只显示记录类型和数量，不展示关卡内容或编辑密钥。

新站已有相同内容时跳过。已有不同内容时默认不勾选，玩家可明确选择替换该项的全部内容。写入前会再次检查已核对的数据是否变化，发生变化时重新展示选择。浏览器存储配额或权限错误会触发尽力回滚，并明确提示回滚失败时可能存在的部分写入。旧站数据始终保留。

## 验证

在仓库根目录运行无依赖测试。

```sh
node --test tests/migration.test.cjs
```

测试使用内存存储和浏览器窗口 mock，覆盖来源验证、人工确认、冲突处理、并发变更检查和写入失败回滚。正式跨域弹窗行为仍需在新旧域部署后检查，尤其是 COOP、弹窗拦截和浏览器存储权限。
