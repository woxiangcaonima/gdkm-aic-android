# AIC 助手（Android）

广东科贸职业学院 AIC 智慧校园的非官方 Android 客户端。第一版做的是**课表直连**：
输入学号密码登录 CAS，按周向新教务系统实时拉取课表，不依赖任何预存快照。

> 非官方项目，与学校无关。仅限本人账号使用，请勿用于批量抓取或分发他人数据。

## 它做了什么

1. `GET /cas_server/login?service=https://jw.gdkm.edu.cn/jsxsd/` 取隐藏字段（`__VIEWSTATE` / `__EVENTVALIDATION`）
2. `POST` 同一地址提交学号密码 → 302 带 `ticket=ST-xxx`
3. 跟随票据访问 jw，建立新教务系统自己的会话（Cookie 按域分开保存）
4. `GET /jsxsd/framework/xsMainV_new.htmlx` 解析 `kbjcmsid`（节次模式）与学期 `2026-2027-1`
5. `GET /jsxsd/framework/mainV_index_loadkb.htmlx?zc=<周>&kbjcmsid=<id>&xnxq01id=<学期>&xswk=false`
6. Jsoup 解析 `table#timetable`，处理 rowspan 并去重，得到该周真实课程
7. 从表头日期（"周一 11-30"）反推「第 1 周是哪天」，存为本机锚点 —— 不硬编码开学日期，换学期自动校准

所以翻到第 15 周、第 16 周，看到的都是服务器当周返回的内容，调课、串课也会跟着变。
拿到的每一周会缓存到本机，再打开先显示、断网也能看。

## 目录

```
app/src/main/java/net/gdkm/aic/
├── MainActivity.kt
├── data/
│   ├── AicClient.kt        CAS 登录 + 课表请求
│   ├── MemoryCookieJar.kt  跨域 Cookie 保存
│   └── ScheduleParser.kt   课表 HTML 解析
└── ui/AppUi.kt             登录页 + 课表页 + 底部导航
```

## 编译方式 A：Android Studio

1. 用 Android Studio 打开本目录（Gradle 会自动同步）
2. 连手机或直接 `Build → Build APK(s)`
3. 产物在 `app/build/outputs/apk/debug/app-debug.apk`

要求 JDK 17、Android SDK 35。

## 编译方式 B：没有电脑，用 GitHub Actions 出包

1. 注册 GitHub，新建一个仓库（Private 即可）
2. 把本目录所有文件传上去（网页端可以拖拽文件夹）
3. 仓库自带 `.github/workflows/build-apk.yml`，推送后自动开始编译
4. 打开仓库的 **Actions** 页 → 最新一次 `Build APK` → 底部 **Artifacts** 下载 `aic-assistant-debug.zip`
5. 解压得到 `app-debug.apk`，传到手机安装（需要允许「安装未知来源应用」）

全程只用手机浏览器就能完成。

## 已知限制

- 只做了课表。成绩、十项全能、学籍等接口已经摸清（见 `docs/API.md`），但界面还没接。
- 图书馆、易班、超星这些是第三方系统，需要各自登录，只能后续用 WebView 或跳转。
- 登录失败常见原因：密码错、账号被锁 30 分钟、或学校改了 CAS 页面字段。
- 没做「记住密码」，App 关闭后会话失效，需要重新登录。

## 设计参考

架构上参考了郑州大学的开源校园客户端 [3beuml/ZZUPocket](https://github.com/3beuml/ZZUPocket)（MIT）的公开思路，
**没有拷贝其代码**：

- 教学周不能靠硬编码开学日期，要有一个显式的「周次锚点」，并且能说明来源
- 课表落本地库，先显示缓存再刷新
- 令牌/凭据只在本机，不经过任何自建中转服务器

## 许可

建议 GPL-3.0：修改者必须同样开源，避免被拿去打包收费。
