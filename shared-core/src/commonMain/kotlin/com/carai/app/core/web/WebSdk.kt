package com.carai.app.core.web

/** 注入到网页的 JS，提供 `window.carai`。网页端用法见 docs/modules/web.md */
internal object WebSdk {
    /**
     * [token] 只有主页面自己拿得到（注入只发生在主框架），跨域 iframe 读不到，因此不能冒充主页面调用方法。
     * 开头判断 origin：注入时网页可能刚好跳走，不能把凭证交给别的网站。
     */
    fun install(origin: String, token: String, methods: Collection<String>): String = """
(function(){
if(location.origin!==${jsString(origin)})return;
if(window.carai&&window.carai.__token===${jsString(token)})return;
var seq=0,waiting={},handlers={},T=${jsString(token)};
function post(o){o.token=T;window.CarAI.postMessage(JSON.stringify(o));}
function call(method,params){return new Promise(function(ok,no){
var id=(++seq)+'-'+Math.random().toString(36).slice(2);waiting[id]=[ok,no];
post({id:id,method:method,params:params||{}});});}
window.carai={__token:T,methods:${jsonArray(methods)},call:call,
has:function(m){return this.methods.indexOf(m)>=0;},
on:function(name,fn){var first=!handlers[name];(handlers[name]=handlers[name]||[]).push(fn);
if(first)call('events.subscribe',{topic:name})['catch'](function(e){delete handlers[name];console.warn('carai.on',name,e);});
return function(){var l=handlers[name]||[];var i=l.indexOf(fn);if(i>=0)l.splice(i,1);
if(!l.length){delete handlers[name];call('events.unsubscribe',{topic:name});}};},
__reply:function(r){var w=waiting[r.id];if(!w)return;delete waiting[r.id];
if(r.ok)w[0](r.data);else{var e=new Error(r.message);e.code=r.code;w[1](e);}},
__event:function(n,d){(handlers[n]||[]).slice().forEach(function(f){try{f(d);}catch(e){console.error(e);}});}};
window.dispatchEvent(new Event('caraiready'));
})();""".trim()

    fun reply(origin: String, token: String, json: String) = guarded(origin, token, "window.carai.__reply(JSON.parse(${jsString(json)}))")

    fun event(origin: String, token: String, name: String, json: String) =
        guarded(origin, token, "window.carai.__event(${jsString(name)},JSON.parse(${jsString(json)}))")

    /** 执行时页面可能已经跳到别处：不是原来的页面就什么也不做，避免把数据交给别的网站 */
    private fun guarded(origin: String, token: String, body: String) =
        "if(location.origin===${jsString(origin)}&&window.carai&&window.carai.__token===${jsString(token)}){$body}"

    private fun jsonArray(items: Collection<String>) = items.joinToString(",", "[", "]") { jsString(it) }
}

/** 转成可以安全拼进脚本的 JS 字符串字面量 */
fun jsString(s: String): String = buildString {
    append('"')
    s.forEach { c ->
        when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            // 控制字符、行分隔符会让脚本语法错误；< 防止拼进 HTML 时提前闭合 script
            c < ' ' || c == '\u2028' || c == '\u2029' || c == '<' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
    }
    append('"')
}
