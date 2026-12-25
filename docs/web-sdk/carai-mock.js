/**
 * 在普通浏览器里开发网页时模拟 window.carai，只在开发环境引入，不要发布到线上。
 * 在 App 里打开时什么也不做，用真实的。
 *
 *   caraiMock.reply('vehicle.current', null)            // 改返回值，也可以传函数 params => 结果
 *   caraiMock.fail('device.scan', 'cancelled')          // 让它失败
 *   caraiMock.emit('theme', {dark: true})               // 触发事件
 *   caraiMock.only(['app.info', 'ui.toast'])            // 模拟权限少的入口
 */
(function () {
  if (window.carai || window.CarAI) return
  var user = { nickname: '测试车主', avatar: '', phone: '138****5678' }
  var current = {
    theme: { dark: false }, language: { language: 'zh-Hans' }, network: { online: true },
    foreground: { foreground: true }, session: user,
  }
  function log(name) { return function (p) { console.info('[carai mock]', name, p); return null } }
  var replies = {
    'app.info': function () { return { platform: 'mock', version: '0.0.0', dark: current.theme.dark, language: current.language.language } },
    'ui.toast': log('ui.toast'),
    'ui.confirm': function (p) { return window.confirm([p.title, p.message].filter(Boolean).join('\n')) },
    'page.close': log('page.close'),
    'page.setTitle': function (p) { document.title = p.title; return null },
    'page.confirmLeave': log('page.confirmLeave'),
    'page.open': function (p) { log('page.open')(p); return true },
    'system.share': log('system.share'),
    'system.copy': log('system.copy'),
    'system.vibrate': log('system.vibrate'),
    'device.location': { latitude: 22.5431, longitude: 114.0579, accuracy: 20 },
    'device.scan': 'https://example.com/code',
    'device.dial': log('device.dial'),
    'account.profile': function () { return current.session },
    'account.login': function () { return current.session !== null },
    'account.ticket': function () { if (!current.session) throw error('unauthorized', '请先登录'); return { ticket: 'mock-ticket', expiresInSeconds: 60 } },
    'media.uploadImages': function (p) { return Array.from({ length: p.count || 1 }, function (_, i) { return 'https://example.com/mock-' + (i + 1) + '.jpg' }) },
    'vehicle.current': { name: '我的车', model: 'CarAI S7', plate: '粤B·***88' },
    'vehicle.status': { battery: 72, range: 410, odometer: 12860, charging: false },
    'app.openPage': function (p) { log('app.openPage')(p); return true },
    'app.track': log('app.track'),
  }
  var handlers = {}
  function error(code, message) { var e = new Error(message); e.code = code; return e }

  window.carai = {
    methods: Object.keys(replies),
    has: function (m) { return this.methods.indexOf(m) >= 0 },
    call: function (method, params) {
      var carai = this
      return new Promise(function (resolve, reject) {
        // 真实调用是异步的，这里也留一点延迟，早点暴露时序问题
        setTimeout(function () {
          if (!carai.has(method)) return reject(error('not_available', '没有这个方法或没有权限：' + method))
          try { var r = replies[method]; resolve(typeof r === 'function' ? r(params || {}) : r) } catch (e) { reject(e) }
        }, 50)
      })
    },
    on: function (name, fn) {
      if (!(name in current)) { console.warn('carai.on', name, '没有这个事件'); return function () {} }
      var list = handlers[name] = handlers[name] || []
      list.push(fn)
      setTimeout(function () { if (list.indexOf(fn) >= 0) fn(current[name]) }, 50)
      return function () { var i = list.indexOf(fn); if (i >= 0) list.splice(i, 1) }
    },
  }
  window.caraiMock = {
    reply: function (method, value) { replies[method] = value },
    fail: function (method, code, message) { replies[method] = function () { throw error(code, message || code) } },
    emit: function (name, data) { current[name] = data; (handlers[name] || []).slice().forEach(function (f) { f(data) }) },
    only: function (methods) { window.carai.methods = methods },
  }
  window.dispatchEvent(new Event('caraiready'))
})()
