import assert from 'node:assert/strict'
import { china, locateNearby, publicMarker, manifestPatch, tagUrl } from './china.ts'
assert.equal(china.map.askLocationOnLaunch, false)
assert.equal(await locateNearby(o => o.fail()), null)
const point = { latitude: 30, longitude: 120 }
assert.deepEqual(await locateNearby(o => {
  assert.equal(o.type, 'gcj02')
  o.success({ ...point, accuracy: 20 })
}), point)
const area = { id: 1, name: '测试社区', exactPosition: point, publicCenter: null }
assert.equal(publicMarker(area), null)
assert.equal(publicMarker({ ...area, publicCenter: { ...point, crs: 'wgs84' } }), null)
assert.deepEqual(publicMarker({ ...area, publicCenter: { ...point, crs: 'gcj02' } }),
  { id: 1, title: '测试社区', ...point })
assert.throws(() => manifestPatch('', ''))
const patch = manifestPatch('wx-demo', 'demo-web')
assert.deepEqual(Object.keys(patch.h5.sdkConfigs.maps), ['tencent'])
assert.equal(patch['mp-weixin'].appid, 'wx-demo')
assert.equal(tagUrl('https://example.cn', '10364'), 'https://example.cn/nest/10364')
for (const host of ['http://localhost:4173', 'https://127.0.0.1', 'https://demo.local', 'https://example.cn/path']) {
  assert.throws(() => tagUrl(host, '10364'))
}
assert.throws(() => tagUrl('https://example.cn', '../10364'))
console.log('通过：腾讯地图配置、按需定位与拒绝回退、公开点位过滤、NFC 链接格式。未调用线上服务。')
