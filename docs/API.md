# 猫箱接力接口

## 本机联调

Node.js 24 在项目根目录运行 `node h5/server.mjs`，浏览器访问 <http://127.0.0.1:4173/map>。这个可选服务只监听 IPv4 回环地址，一次为一位演示者提供数据。关闭进程后新数据消失。双击 HTML 走浏览器本地存储，微信版走微信本地缓存，三者各自独立。

HTTP 请求和响应均为 UTF-8 JSON。POST 需指定 `Content-Type: application/json`。种子记录由 [demo.js](../wechat/miniprogram/demo.js) 按北京时间生成。初始 336 条记录中有一部分属于「热心邻居」，因此初始积分大于 0。地点和身份均为示例。

|方法与路径|输入|返回|
|---|---|---|
|GET /api/sites|无|点位数组。id 为字符串，name 为社区名，cats 为猫名，x、y 为示意图百分比，task 为共建任务|
|GET /api/events?nest=10364&date=2026-12-13|nest 必填，date 可省略，按北京时间筛选|指定猫箱便签数组，含种子数据。无记录返回 []|
|GET /api/state|无|{actions,claims}，只含本次进程新增的照护记录和认领表。客户端另行合并种子记录|
|POST /api/action|见下例|首次 201，重复 200。返回 {duplicate,action}，重复时不再记分|
|POST /api/claim|{"site":0,"by":"热心邻居"}|site 是 /api/sites 的整数下标 0、1 或 2。返回完整认领表，例如 {"0":"热心邻居"}。先认领先保留|
|GET /api/points|无|{balance,level,ledger,previewFen}。ledger 为我的记录，试算金额以分为单位，最多 3900 分人民币|

### 记录一次照护

```http
POST /api/action HTTP/1.1
Host: 127.0.0.1:4173
Content-Type: application/json
Idempotency-Key: care-example-001

{"nest":"10364","type":"water","by":"热心邻居","note":"换过清水，碗也洗好了。"}
```

```json
{"duplicate":false,"action":{"nest":"10364","type":"water","at":1797091200000,"by":"热心邻居","note":"换过清水，碗也洗好了。","photo":"","avatar":22,"points":5,"mine":true,"seed":false}}
```

nest、type 必填。by 默认热心邻居，最多保留 12 个字符。note 最多 100 个字符，省略时用该动作的默认留言。photo 可省略或传 JPEG Data URL。at 为毫秒时间戳。服务端决定时间和积分，客户端传入的 points 无效。种子数据的 type 为中文动作名，新记录使用下表代码。avatar 是本地头像序号。

|type|动作|积分|
|---|---|---:|
|water|换水|5|
|clean|清洁|8|
|feed|添粮|5|
|watch|观察|3|
|hinge|检查门扇|6|
|bedding|更换垫料|10|
|rain|防雨检查|6|
|repair|维修猫箱|15|

同一请求重试可使用相同 Idempotency-Key 和相同请求正文。同一键改变正文返回 409。即使没有传键，同地点、昵称、动作、留言在 60 秒内重复也只计一次。错误返回 `{"error":"fields"}` 等。400 参数错误，403 非本机来源，404 路由不存在，413 请求体超过 900000 个字符，415 非 JSON。

## 接入服务商时的边界

下列能力没有开通。正式接入时需由相应平台提供权限和参数。

- 微信身份。客户端通过 [wx.login](https://developers.weixin.qq.com/miniprogram/dev/api/open-api/login/wx.login.html) 取得临时代码，业务端通过 code2Session 换取身份并签发短期会话。服务端从会话确定接力人、档案发起人和编辑权限，不能以昵称或卡片编号当身份凭证。
- 地图。示意图不请求定位。若启用腾讯地图，使用 [国内配置](../china.ts) 里的 GCJ-02 社区中心点，在用户主动点「附近」时申请权限。拒绝后仍展示列表。公开数据不下发实际猫箱坐标。
- 媒体与猫咪档案。本版照片保存在本机，接力人发起和更新为展示。多人版需要有权限的图片上传、内容审核、删除以及带版本号的档案修改。不要把原图位置元数据带到公开时间线。
- 积分与购物。Demo 跳转淘宝 pidan 搜索，100 积分试算 1 元。未接商家账户、优惠券或付款。正式业务需商家提供会员授权、可用权益查询、核销、退款撤销和签名回调。记账按接力事件唯一编号防重，核销按订单和回调编号防重，客户端不决定金额。
- NFC。读写和编号跳转详见 [测试贴纸](NFC.md)。本地演示不需要域名、微信密钥、地图 Key 或付费云资源。
