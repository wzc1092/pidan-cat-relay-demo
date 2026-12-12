# 快装猫箱一号 · 爱心接力

在小区或校园看到猫箱时，手机轻碰黄色贴纸，看看谁刚换过水、猫咪今天有没有来。做完一件小事，给下一位邻居留张便签。

[**下载离线 HTML**](https://github.com/wzc1092/pidan-cat-relay-demo/releases/latest/download/Cat-Relay-Demo.html)　·　[**完整 ZIP**](https://github.com/wzc1092/pidan-cat-relay-demo/releases/latest/download/Cat-Relay-Demo.zip)　·　[**Figma 交互演示**](https://www.figma.com/proto/ARyxGKe2oOhiBNYRm3rhn4/Cat-Relay-Notes?node-id=0-2&page-id=0%3A1&starting-point-node-id=0%3A2&scaling=scale-down&content-scaling=fixed)　·　[设计画布](https://www.figma.com/design/ARyxGKe2oOhiBNYRm3rhn4/Cat-Relay-Notes)　·　[下载 .fig](https://github.com/wzc1092/pidan-cat-relay-demo/releases/latest/download/Cat-Relay.fig)

## 礼盒与手撕便签版 · v1.1.0

八种照护行动都有独立图标。保存记录后，戴墨镜的小橘会从礼盒中探出头，显示本次获得的积分。邻居的留言贴在五种颜色的手撕便签上，点日历可以按日期翻看。

![猫箱地图、双猫档案、打卡便签、积分奖励、勋章板、积分明细、日历与最新接力](screens/overview.jpg)

## 一分钟体验

1. 下载单个 HTML 直接用浏览器打开，或解压完整 ZIP 后打开「体验入口.html」。照片、头像、视频和制作资料已内嵌，体验主流程无需联网。
2. 进入地图，点幸福家园，认识小橘和芝麻。向上滑动看邻居留下的便签，点日历选一天，查看当时的动作和照片。
3. 点「我来接力」，选换水、清洁等八种动作之一，写一句话，添加照片后保存。戴墨镜的小橘会从礼盒里探出头。点弹窗中的「查看我的积分」，查看勋章、邻居评价和每笔积分，也可以摸摸猫。
4. 在「发起共建」中认领任务，或下载 [门件 STL、开孔纸样及制作资料](h5/public/kit.zip)。[安装附册](h5/public/guide.pdf) 可单独查看。

这个活动提案用同一套视觉连接线下猫箱和线上接力。三处示意点位、24 个虚构昵称和 336 条动态样例用来演示跨日期的照护记录。猫咪档案展示发起人和更新人，暂不开放外部编辑。所有积分、等级及评价仅供演示。淘宝按钮打开 pidan 搜索页，抵扣只在本机试算。

## 工程与验证

|入口|适用场景|
|---|---|
|[H5 源码](h5/public/) · [构建脚本](build-demo.mjs)|原生 HTML、CSS、JavaScript。根目录运行 `node build-demo.mjs` 生成单文件|
|[微信原生小程序](wechat/)|微信开发者工具导入 wechat，游客配置用于模拟。手机读写需相应真机调试权限。未提交上线|
|[NFC 写入与核对](docs/NFC.md) · [测试贴纸](测试贴纸/)|安卓微信前台读写与手动编号入口，HTML 提供模拟轻碰|
|[本机 API 与接入说明](docs/API.md) · [接口实现](h5/server.mjs)|运行 `node h5/server.mjs` 后打开 <http://127.0.0.1:4173/map>。无需云服务|
|[新版设计源文件](design/Cat-Relay.fig)|51 个画面，含跳转。文字输入、滚动、日期筛选与照片保存用 HTML 体验|

本项目使用 H5 和原生微信小程序。使用 Node.js 24 在根目录运行下列命令，默认不需要安装依赖。

```sh
node tags.mjs
node test.mjs
node tests/writer.mjs
node tests/api.mjs
```

在装有微信开发者工具的 Windows 上可运行 `node compile.mjs` 检查模板和样式。自定义安装路径用 WX_DEVTOOLS 指定。在已有 Playwright 和 Chrome 的环境运行 `node tests/demo.cjs` 会刷新 screens 目录的示例截图。

## 数据与素材

使用自带样例即可体验，不必提供微信身份或实际位置。自行添加的昵称、照片和记录保存在当前设备，请勿上传真实住址、猫箱精确坐标、私人照片或本机项目配置。示意场景和模拟活动数据不代表实际投放效果。项目用于设计展示和测试，品牌名称和标识归相应权利人所有。
