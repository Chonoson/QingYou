# 轻柚 (QingYou) — 西南石油大学教务客户端设计文档

## 1. 背景与目标
- **项目来源**：基于开源项目 [HZzzHe/GzmtuView](https://github.com/HZzzHe/GzmtuView)（上游提交 `216e76feea39f250bf26bf2ad2aa9460f5dc8c5e`，Apache License 2.0）进行衍生开发。
- **目标院校**：西南石油大学（SWPU，支持成都校区与南充校区）。
- **核心目标**：
  - 保留原版 Liquid Glass（液态玻璃）原生 Android (Kotlin + Jetpack Compose) 体验。
  - 将正方 9.0 (`jwglxt`) 数据层整体替换为适配 `https://deanservices.swpu.edu.cn`（金智教育 Wisedu EMAP）的客户端层。
  - 新增：**教务处新闻与通知**、**月视图小日历**（联动国务院节假日调休 + 个人课表 + 考试日期）、**宿舍电费快捷入口**（跳转后勤服务网 `https://hqfw.swpu.edu.cn`）。
  - 移除广州航海学院专属模块：体测计算 (`PhysicalTest`)、广州气候回归电费估算 (`ElectricFee` / `WeatherService` / `weather_pack.json`)。

## 2. 非目标 (Non-Goals)
- 不做自动抢课、自动评教或高频爬虫请求。
- 不自建云端服务器或中转服务器，不收集/上传任何学生账号、密码、Cookie、课表、考试或成绩数据。
- 不替后勤系统保存或代理电费账号。

## 3. 技术方案：方案 C（WebView 会话 + 原生金智 JSON + `EduClient` 抽象接口）
- **`EduClient` 抽象接口**：将 UI、同步服务 (`DailySync`)、本地缓存与教务系统实现解耦。当前实现为 `WiseduSwpuClient`；未来如需切换纯原生模拟登录，只需新增一个 `EduClient` 实现类，无需改动 UI、缓存或桌面小组件。
- **HTTPS 强制升级**：`deanservices.swpu.edu.cn` 未登录直接访问会重定向至 `http://`（端口 80 丢包超时），因此登录页直连 HTTPS 入口并在 WebView 与 OkHttp 层将 `http://deanservices.swpu.edu.cn` 强制升级为 `https://`。
- **已验证的金智接口**：
  - 学期列表：`GET /jwapp/sys/homeapp/api/home/kb/xnxq.do`
  - 学期周次与开学日期：`GET /jwapp/sys/homeapp/api/home/getTermWeeks.do?termCode=<XNXQDM>`
  - 学生课表：`GET /jwapp/sys/wdkb/*default/index.do` 初始化 `_WEU` 后 `POST /jwapp/sys/wdkb/modules/xskcb/cxxszhxqkb.do`
  - 考试安排：`GET /jwapp/sys/homeapp/api/home/student/exams.do?termCode=<XNXQDM>`
  - 成绩明细：`GET /jwapp/sys/cjcx/*default/index.do` 初始化 `_WEU` 后 `POST /jwapp/sys/cjcx/modules/cjcx/xscjcx.do`（兜底 `homeapp/api/home/student/scores.do`）
  - 官方绩点：`POST /jwapp/sys/cjcx/modules/cjcx/gpacx.do`
- **教务处新闻与通知（免登录公开接口）**：
  - 抓取 `https://www.swpu.edu.cn/dean/tzgg.htm`（通知公告）与 `https://www.swpu.edu.cn/dean/xwbd.htm`（新闻报道）及正文、附件链接。

## 4. 隐私与本地存储边界（严格执行）
| 数据类别 | 存储位置 | 加密/隔离 | 退出登录/清理策略 |
| --- | --- | --- | --- |
| 教务会话 Cookie (`JSESSIONID`, `_WEU` 等) | 仅本机 `EncryptedSharedPreferences` + WebView `CookieManager` | AndroidX `security-crypto` AES256-GCM 加密，`allowBackup="false"` | 退出登录时彻底清空（含 WebView Cookie） |
| 个人课表、考试安排、成绩与 GPA、跳过课程/偏好 | 仅本机应用私有目录 (`filesDir` / DataStore) | 系统应用沙盒隔离，禁止系统云备份 (`allowBackup="false"`) | 退出登录时彻底清空个人课表/考试/成绩缓存 |
| 崩溃日志 (`CrashGuard`) | 仅本机私有目录 | 自动脱敏 `Cookie:`、`JSESSIONID`、`_WEU` 等敏感字段 | 用户手动复制或关闭清除 |
| 教务处公开通知与新闻列表 | 仅本机缓存目录 (`cacheDir/dean_news_cache.json`) | 与个人目录隔离，请求不携带教务 Cookie | 设置页提供一键清除公共缓存 |
| 宿舍电费入口 | **不存储任何数据** | 通过系统浏览器/外部打开 `https://hqfw.swpu.edu.cn` | 无本地残留 |

## 5. Apache License 2.0 合规
- 保留原仓库 `LICENSE` 全文（Apache License 2.0）。
- 保留 `NOTICE` 中 `HZzzHe`（`GZMTU View`）及仍使用的第三方组件声明（AOSP、`AndroidLiquidGlass`、`Shapes`、`MiSans`、`NexioUI`），移除已删除的 Open-Meteo 离线气象声明，并新增 `轻柚 (QingYou)` 的衍生作品版权声明与修改摘要。
- 包名与目录重构为 `com.qingyou.swpu`。
