# AIC 学生系统 接口笔记

> 目标：`https://aic.gdkm.edu.cn` 及关联子系统
> 记录时间：2026-12-04
> 用途：开发非官方 Android 客户端
> 隐私说明：本文件不记录学号、姓名、成绩等个人数据，只记录接口结构与字段定义

---

## 1. 架构总览

```
                 ┌──────────────────────────────┐
                 │  CAS 统一身份认证             │
                 │  aic.gdkm.edu.cn/cas_server   │
                 └──────────────┬───────────────┘
                                │ 一次登录，ticket 分发
        ┌───────────────┬───────┴───────┬──────────────┐
        ▼               ▼               ▼              ▼
   AIC 学生端       新教务系统        质量平台       图书馆
   /xsgl/xs/...    jw.gdkm.edu.cn   zl.gdkm.edu.cn  lib.gdkmxy.cn
   (.aspx 网页)    (强智 jsxsd)     (CAS 接入)      (:8083)
```

**关键结论**

1. 所有子系统共用**同一套 CAS 登录**，一次登录后分别换票即可
2. AIC 学生端是传统 ASP.NET WebForms，数据全在 HTML 里
3. 新教务系统（課表所在）为**强智科技 jsxsd**，返回 HTML 片段
4. 图书馆是独立系统，走加密跳转，最难对接

---

## 2. CAS 登录

### 2.1 账号密码

```
GET  /cas_server/login?service=<业务地址>
POST /cas_server/login?service=<业务地址>
```

POST 表单字段：

| 字段 | 说明 |
|---|---|
| `__VIEWSTATE` | 从 GET 页面取，每次不同 |
| `__VIEWSTATEGENERATOR` | 固定 `F768F88A` |
| `__EVENTVALIDATION` | 从 GET 页面取 |
| `signupInputUserName` | 学号 |
| `signupInputPassword` | 密码 |
| `btn_login` | `登　录`（中间是全角空格） |

成功 → `302` 到 `<service>?ticket=ST-xxxx` → 业务系统用 ticket 换会话。

**实现要点**

- GET 与 POST 之间必须复用同一个 CookieJar
- 关闭自动重定向，手动截取 302 的 Location
- `service` 两次必须完全一致

### 2.2 扫码登录

```
GET /wxscan/GetQrCode.ashx              → { uuid, img }
GET /wxscan/wait.ashx?uuid=&service=    → { code, ticket }
GET /wxscan/getparams.ashx              → { checktime, qrcodetimeout, outqrcode }
```

`code == 200` 时取 `ticket`，拼 `service?ticket=` 跳转。
企业微信：`/cas_server/wxlogin`、`wait.ashx?type=qyscan`。

### 2.3 退出

```
GET /cas_server/logout
```

---

## 3. AIC 学生端接口

统一前缀：`https://aic.gdkm.edu.cn/xsgl/xs/`

| 模块 | 路径 | 格式 | 备注 |
|---|---|---|---|
| 首页 | `/default/Default.aspx` | HTML | 含未读数、菜单、公告 |
| 学籍信息 | `/xsda/xjxx.aspx?action=select_all&id=a1` | HTML | 表单式 |
| 学生档案 | `/xsda/xsda.aspx?action=select_all&id=a1` | HTML | |
| 家庭成员 | `/xsda/jtcy.aspx?action=select_all` | HTML | |
| 联系方式 | `/xsda/lxfs.aspx?action=select_all` | HTML | |
| 学习经历 | `/xsda/xxjl.aspx?action=select_all` | HTML | |
| 家长情况 | `/xsda/jzxqk.aspx?action=select_all` | HTML | |
| **学习成绩** | `/xsda/xscj.aspx?action=select_all` | HTML 表格 | 见 3.1 |
| 学生获奖 | `/xsda/xshj.aspx?action=select_all` | HTML | |
| 新闻公告 | `/xw/xw_list.aspx?action=select_all` | HTML | 未抓取验证 |
| 公告详情 | `/xw/xw_list_edit.aspx?action=mod&id=<guid>` | HTML | id 为 GUID |
| 消息中心 | `/index/message_list.aspx` | HTML | |
| 问卷 | `/wj/wj_dj.aspx?action=select_all` | HTML | |
| 学生评价 | `/xspj/pj_ap.aspx` | HTML | |
| 我的社团 | `/st/st_cy.aspx?action=select_all` | HTML | |
| 社团列表 | `/gzs/gzs_list.aspx?action=select_all` | HTML | |
| 毕业去向 | `/bylx/bylx_person.aspx?action=select_all` | HTML | |
| 缴费统计 | `/xsjf/tj.aspx` | HTML | |
| 密码修改 | `/index/passchange.aspx` | HTML | |
| 有问必答 | `/ywbd/connect.aspx` | HTML | |

未登录访问任意页面 → `302` 到 `/xsgl/xs/error.aspx`

### 3.1 成绩接口结构

```
GET /xsgl/xs/xsda/xscj.aspx?action=select_all
```

返回 HTML，表格 `id="simple-table"`，列头是 `input[value]`：

```
学号 | 姓名 | 学年学期 | 课程名称 | 成绩 | 补考成绩 | 清考成绩 | 学分 | 任课老师
```

> 抓到的样本只有表头、无数据行，说明数据行依赖学期筛选（`Button3` 提交学年学期）。实际实现需先取页面，再按学期提交。

### 3.2 十项全能（JSON）

```
GET /SXQN1/api/Intergral/GetStuDetail?page=1&limit=100
```

`data` 为数组，字段：

| 字段 | 含义 |
|---|---|
| `id` | 记录 GUID |
| `学生关键字` / `学号` | 学号 |
| `姓名` | 姓名 |
| `年级` / `院系名称` / `专业名称` / `行政班名称` | 学籍归属 |
| `活动或比赛` | 活动名称 |
| `类型` | 德育 / 智育 / 体育 / 美育 / 劳育 |
| `级别` | 院级 / 校级 / 省级 |
| `五育十项` | 十项条目 |
| `明细` / `获奖奖项` / `获奖时间` | 明细 |
| `分值` | 得分 |
| `数据来源` | 如"积分导入" |

页面容器：`/SXQN1/studentSide/FiveFertilityDecathlon.html`

### 3.3 当前用户

```
GET /SXQN1/api/Login/getUserMsg
→ { code:"200", data:{ id, userName, cardNum, departmentName } }
```

### 3.4 十项全能页面登录

```
GET /SXQN1/api/login/Page_Load?sid=<学号>&ticket=<ticket>
```

由首页 `slogin.aspx?AppId=<固定值>` 生成一次性跳转，`ticket` 每次不同。

---

## 4. 新教务系统（课表 / 成绩 / 选课）

域名 `http://jw.gdkm.edu.cn`，系统为强智科技 jsxsd。

### 4.1 登录方式

无会话访问 `/jsxsd/` 返回：

```html
<script>window.location.href='https://aic.gdkm.edu.cn/cas_server/?service=http%3A%2F%2Fjw.gdkm.edu.cn%2Fjsxsd%2F'</script>
```

**jw 也走同一个 CAS**：登录 CAS 后带 ticket 访问 `http://jw.gdkm.edu.cn/jsxsd/` 即建立会话。

### 4.2 主要接口

| 功能 | 路径 | 格式 |
|---|---|---|
| 学生主页 | `/jsxsd/framework/xsMainV.htmlx` | HTML |
| 主页含公告 | `/jsxsd/framework/xsMainV_new.htmlx?t1=1&ggflag=&jumpid=` | HTML |
| **周课表** | `/jsxsd/framework/mainV_index_loadkb.htmlx?zc=<周次>&kbjcmsid=<id>` | HTML 表格 |
| 周历表 | `/jsxsd/framework/mainv_zltable.jsp?ny=<年-月>` | HTML |
| 主题色 | `POST /jsxsd/comm/findUsercolor` | JSON |
| 学生照片 | `/jsxsd/comm/zpLoad?lxmc=3` | 图片 |
| 课程二维码 | `/jsxsd/jsxx/ewmck?id=<id>` | 图片 |

菜单功能：学期理论课表、课程成绩查询、学生选课中心、考试安排查询、缓考申请、培养方案明细。

### 4.3 课表 HTML 结构（重点）

```
table#timetable.qz-weeklyTable
 ├ thead > tr > th         ← 第1列"节次"，其余 周一…周日（含日期）
 └ tr > td.qz-weeklyTable-td
      └ div.td-cell
          └ ul.courselists
              └ li.courselists-item
                  ├ div.qz-hasCourse-title       → 课程名
                  └ div.qz-hasCourse-detailitem  → 逐条明细：
                       教师：xxx
                       01~04节
                       [4,10,14,16周] 星期四
                       7号楼-109生物化学实验室
```

解析建议：

1. 遍历 `td`，按列索引映射星期
2. `li` 取 `qz-hasCourse-title` 为课程名
3. `detailitem` 按文本前缀分类：`教师：` / `\d+~\d+节` / `[...周]` / 其余为地点
4. `qz-mixrow` 为跨行合并，需按 `rowspan` 计算节次

> `zc` 是周次（样本为第 14 周），`kbjcmsid` 是课表 scheme id，由主页下发，客户端需先请求主页再取该值。

---

## 5. SSO 跳转机制

AIC 跳往子系统（十项全能、图书馆、OA、流程）统一走：

```
GET /xsgl/xs/index/ilogin/klogin.aspx?link=<目标地址>
```

返回过渡页，内含：

```html
<input id="txt_A8" value="https://aic.gdkm.edu.cn/tsgsso/Default.aspx?NO=<学号>&code=<域名>&P=<一次性hash>&id=1&U=<路径>">
<meta http-equiv="refresh" content="1;URL='<同上>'">
```

要点：

- `P` 为一次性令牌，**每次登录都会变**，不能缓存
- 目标系统校验 `NO + P` 后下发自身会话
- 客户端取 `txt_A8` 的值直接请求，不要等 refresh

另一条：`slogin.aspx?AppId=<固定AppId>` → 内部应用（如 SXQN1）

---

## 6. 外部系统

| 系统 | 地址 | 可行性 |
|---|---|---|
| 新教务系统 | jw.gdkm.edu.cn | ✅ 同 CAS，可对接 |
| 质量平台 | zl.gdkm.edu.cn/caslogin | ✅ 同 CAS |
| 十项全能 | aic.gdkm.edu.cn/SXQN1 | ✅ JSON |
| 创新创业 | cxcy.gdkm.edu.cn:8089 | 需验证 |
| **图书馆** | lib.gdkmxy.cn:8083/WDTSG/Login_ZFDDDL?verify= | ⚠️ 加密跳转，抓包请求失败（状态 -4） |
| 超星（网络教学/科贸e线） | *.chaoxing.com | ❌ 第三方，走 WebView |
| 易班 | 第三方 | ❌ 走 WebView |
| 华学教育 | 第三方 | ❌ 走 WebView |

> 图书馆的 `Login_ZFDDDL?verify=` 是加密串，需逆向前端 JS。建议第一阶段直接 WebView。

---

## 7. 待补充

- [ ] 通知公告列表 `xw_list.aspx` 的实际响应（本次未抓）
- [ ] 成绩页带学期参数后的数据行
- [ ] 课表主页下发的 `kbjcmsid` 来源字段
- [ ] 图书馆 SSO 加密串算法（或放弃走 WebView）
- [ ] 考试安排、选课中心接口

---

## 8. 风险与注意

1. **接口全在 HTML 里**，改版即失效，客户端须保留 WebView 降级
2. **一次性令牌**（`P`、`ticket`）不可缓存，每次重新获取
3. **风控**：高频请求可能触发限制，控制频率
4. **隐私**：接口返回的真实学号、姓名不得写入日志或上传
5. **合规**：接口来自对本人账号流量分析，仅用于个人客户端，不得批量采集
