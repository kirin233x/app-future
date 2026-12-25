/**
 * CarAI App 注入网页的 window.carai。给网页工程用：复制到工程里即可。
 * 说明见 docs/modules/web.md；App 增减方法时和 carai-mock.js 一起更新。
 */

/** 方法名 → [参数, 返回值] */
interface CaraiMethods {
  'app.info': [void, { platform: string; version: string; dark: boolean; language: string }]
  'ui.toast': [{ text: string }, null]
  'ui.confirm': [{ title: string; message?: string }, boolean]
  /** result 交给打开网页的页面 */
  'page.close': [{ result?: unknown } | void, null]
  'page.setTitle': [{ title: string }, null]
  /** 有没提交的内容时调用；提交后传空串取消 */
  'page.confirmLeave': [{ message: string }, null]
  /** carai:// 只能打开对外开放的页面；https 新开一个网页 */
  'page.open': [{ url: string }, boolean]
  'system.share': [{ text: string; url?: string; title?: string }, null]
  'system.copy': [{ text: string }, null]
  'system.vibrate': [{ type?: 'light' | 'medium' | 'heavy' | 'success' | 'warning' | 'error' } | void, null]
  /** GCJ-02 坐标 */
  'device.location': [void, { latitude: number; longitude: number; accuracy: number }]
  /** 码的内容；用户取消时失败，code = cancelled */
  'device.scan': [void, string]
  'device.dial': [{ phone: string }, null]
  'account.profile': [void, CaraiUser | null]
  /** 返回是否已登录；没登录会打开登录页，结果用 session 事件等 */
  'account.login': [void, boolean]
  /** 一次性票据，交给自己的服务端换登录态 */
  'account.ticket': [void, { ticket: string; expiresInSeconds: number }]
  /** 返回上传后的地址；count 最多 9 */
  'media.uploadImages': [{ count?: number; source?: 'album' | 'camera' } | void, string[]]
  'vehicle.current': [void, { name: string; model: string; plate: string } | null]
  'vehicle.status': [void, { battery: number; range: number; odometer: number; charging: boolean }]
  'app.openPage': [{ page: string; params?: Record<string, unknown> }, boolean]
  'app.track': [{ name: string; params?: Record<string, unknown> }, null]
}

/** 事件名 → 数据。订阅后先收到当前值 */
interface CaraiEvents {
  theme: { dark: boolean }
  language: { language: string }
  network: { online: boolean }
  foreground: { foreground: boolean }
  session: CaraiUser | null
}

/** 手机号已脱敏 */
interface CaraiUser { nickname: string; avatar: string; phone: string }

/** 调用失败时 Promise 拒绝的对象 */
interface CaraiError extends Error {
  code: 'not_available' | 'invalid_params' | 'unauthorized' | 'permission_denied' | 'cancelled' | 'too_many_calls' | 'error' | (string & {})
}

interface Carai {
  /** 这个网站、这个入口能用的方法 */
  readonly methods: string[]
  has(method: string): boolean
  call<M extends keyof CaraiMethods>(
    method: M,
    ...params: void extends CaraiMethods[M][0] ? [params?: Exclude<CaraiMethods[M][0], void>] : [params: CaraiMethods[M][0]]
  ): Promise<CaraiMethods[M][1]>
  /** 返回取消订阅的函数 */
  on<E extends keyof CaraiEvents>(event: E, handler: (data: CaraiEvents[E]) => void): () => void
}

interface Window { carai?: Carai }
interface WindowEventMap { caraiready: Event }
