# NFC 测试贴纸与猫箱编号

## 在本地体验

打开 HTML，在猫箱地图点「模拟轻碰」选择点位。也可在文件地址后追加 `?id=10364`。HTML 只模拟入口，不读写硬件。微信开发者工具导入 wechat 文件夹，在编译模式选择对应的 NFC 入口测试，或手动进入「NFC 碰一碰」输入编号。

|猫箱|单条 NDEF 文本记录|原始 NDEF 消息|
|---|---|---|
|幸福家园|pidan:relay:demo:10364|[10364.ndef](../测试贴纸/10364.ndef)|
|花样家园|pidan:relay:demo:10365|[10365.ndef](../测试贴纸/10365.ndef)|
|青禾大学|pidan:relay:demo:10366|[10366.ndef](../测试贴纸/10366.ndef)|

## 写入与核对

1. 在具备真机调试权限、系统 NFC 已打开的安卓手机上打开微信版。准备一张空白、已格式化、可写的 NDEF 测试贴。移开银行卡、门禁卡及其他贴纸。
2. 在地图点「NFC 碰一碰 → 写入测试贴纸 · 读回核对」，选择猫箱。确认屏幕上的编号和文本后点「写入空白测试贴」，再次确认后才靠近。程序遇到已报告有内容或没有可判断的消息列表时取消。请只用专用空白测试贴，系统返回的空消息列表不能保证标签的全部存储区为空。
3. 写入提示出现后移开贴纸。点「读回核对」，再次靠近。编号一致才算核对通过。再回到「开始读贴纸」检查进入对应地点。遇到超时、权限不足或无法判断空白，用手动编号继续。iPhone 用编号入口。
4. 若用其他写卡器，选择 **Text 文本**，只填表格中间一列，UTF-8，保留一条记录即可。支持导入原始 NDEF 消息的写卡器才使用 .ndef 文件。不要把文件名或二进制转成文本。无需锁卡。

## 程序和格式

- [写卡页](../wechat/miniprogram/pages/write/index.js) 负责选点、确认和比对。[写卡逻辑](../wechat/miniprogram/write-tag.js) 使用 getNFCAdapter → onDiscovered → getNdef → connect → writeNdefMessage({texts:[文本]})。只处理第一次发现，等待 18 秒后退出，离开页面停止监听。
- [读卡逻辑](../wechat/miniprogram/nfc.js) 校验单条文本记录及前缀，再交由点位白名单匹配。测试贴只含编号，不含用户身份、坐标或积分。文本贴需要先打开小程序，不能在系统桌面直接唤起微信。
- 运行 `node tags.mjs` 可重新生成三张测试消息。格式为 D1、类型长度 01、载荷长度、54（T）、02、语言 en、UTF-8 文本。原始消息不含芯片内存页、TLV 或锁定位。
- [生成器](../tags.mjs) 中 website、schemeRequest、schemeRecords 仅作为日后有正式站点或设备权限时的格式示例。正式链接与演示编号隔离。本包未签发微信 Scheme。
- 微信接口参考 [发现标签](https://developers.weixin.qq.com/miniprogram/dev/api/device/nfc/NFCAdapter.onDiscovered.html) 和 [写入 NDEF](https://developers.weixin.qq.com/miniprogram/dev/api/device/nfc/Ndef.writeNdefMessage.html)。本版验证覆盖生成、解析和模拟回调，尚未用真实手机及贴纸完成写入。
