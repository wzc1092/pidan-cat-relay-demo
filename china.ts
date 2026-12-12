// 客户端可见的国内版默认值。这里不放服务端密钥或实际猫窝坐标。
export const china = {
  market: 'CN',
  locale: 'zh-CN',
  timeZone: 'Asia/Shanghai',
  map: {
    provider: 'tencent',
    coordinateType: 'gcj02',
    publicLevel: 'community-or-campus',
    askLocationOnLaunch: false,
    fallback: 'area-list',
  },
  cloud: { enabled: false, region: '中国大陆', media: 'local', database: 'local' },
  metrics: ['nfc_open', 'first_care', 'return_care', 'invite_open', 'build_claim', 'build_completed'],
} as const

// 仅在用户主动选择“附近”时调用。定位结果留在端内，拒绝定位仍可选社区。
type Point = { latitude: number; longitude: number }
type Locate = (options: {
  type: 'gcj02'; success: (point: Point) => void; fail: () => void
}) => void

export function locateNearby(locate: Locate): Promise<Point | null> {
  return new Promise(resolve => locate({
    type: china.map.coordinateType,
    success: ({ latitude, longitude }) => resolve({ latitude, longitude }),
    fail: () => resolve(null),
  }))
}

// 由服务端从审核过的公共区域表生成展示点，缺失时不使用猫箱坐标补位。
type Area = { id: number; name: string; publicCenter: (Point & { crs: string }) | null }
export function publicMarker(area: Area) {
  const p = area.publicCenter
  if (!p || p.crs !== china.map.coordinateType ||
      !Number.isFinite(p.latitude) || !Number.isFinite(p.longitude) ||
      Math.abs(p.latitude) > 90 || Math.abs(p.longitude) > 180) return null
  return { id: area.id, title: area.name, latitude: p.latitude, longitude: p.longitude }
}

// 生成 uni-app manifest.json 对应部分，构建时合入，绝不注入 AppSecret。
export function manifestPatch(appId: string, tencentWebKey: string) {
  if (!appId.trim() || !tencentWebKey.trim()) throw new Error('需配置小程序 AppID 和腾讯地图 Web Key')
  return {
    'mp-weixin': {
      appid: appId.trim(),
      permission: { 'scope.userLocation': { desc: '仅在你点击附近时，用于查找周边的社区或校园' } },
      requiredPrivateInfos: ['getLocation'],
    },
    h5: { sdkConfigs: { maps: { tencent: { key: tencentWebKey.trim() } } } },
  }
}

export function tagUrl(origin: string, id: string) {
  const url = new URL(origin)
  if (url.protocol !== 'https:' || url.origin !== origin.replace(/\/$/, '') ||
      !url.hostname.includes('.') || /^[\d.]+$/.test(url.hostname) ||
      /\.(local|localhost|invalid|test|example)$/.test(url.hostname) || !/^\d{5,12}$/.test(id))
    throw new Error('请填写正式 HTTPS 站点根域名和数字猫箱编号')
  return url.origin + '/nest/' + id
}
