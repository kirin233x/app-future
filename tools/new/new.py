#!/usr/bin/env python3
"""脚手架：生成能直接编译、带单测的骨架，并登记好所有该登记的地方。新业务、新页面一律从这里开始。

  python3 tools/new/new.py feature trip_record 行程记录 [--login]
      一整条业务：Model + Repository + 模块容器 XxxGraph + Mock 接口 + 单测 + 列表页 + 详情页
  python3 tools/new/new.py page trip_setting 行程设置 --dir trip [--login]
      只加一个空白页面（数据用现成的 Repository）

名称用英文小写加下划线，单数。生成的代码里有「TODO(骨架)」标记，按注释改完后删掉标记，否则提交检查不通过。
"""
import argparse
import json
import os
import re
import sys

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
DOMAIN = 'shared-domain/src/commonMain/kotlin/com/carai/app/domain/'
TEST = 'shared-domain/src/commonTest/kotlin/com/carai/app/domain/'
UI = 'shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui/'
PAGES = UI + 'router/Pages.kt'
GRAPH = DOMAIN + 'AppGraph.kt'
MOCK = DOMAIN + 'api/MockApi.kt'

MODEL = '''package com.carai.app.domain.@pkg@

import com.carai.app.core.net.ApiEnvelope
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.unwrap
import com.carai.app.core.paging.Page
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.domain.common.PageDto
import kotlinx.serialization.Serializable

/** @title@。TODO(骨架)：按接口文档改字段；除 id 外都给默认值，后端少返回一个字段时不会整页失败 */
@Serializable
data class @Class@(
    val id: String,
    val title: String = "",
    val description: String = "",
)

interface @Class@Repository {
    /** [cursor] 为 null 表示第一页 */
    suspend fun list(cursor: String?, size: Int): AppResult<Page<@Class@>>
    suspend fun detail(id: String): AppResult<@Class@>
}

class Remote@Class@Repository(private val http: HttpClient) : @Class@Repository {
    // TODO(骨架)：按接口文档改路径和参数
    override suspend fun list(cursor: String?, size: Int) =
        http.get<ApiEnvelope<PageDto<@Class@>>>("/@path@", mapOf("cursor" to cursor, "size" to size)).unwrap().map { it.toPage() }

    override suspend fun detail(id: String) = http.get<ApiEnvelope<@Class@>>("/@path@/$id").unwrap()
}
'''

GRAPH_FILE = '''package com.carai.app.domain.@pkg@

import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph

/** @title@ */
class @Class@Graph(private val ctx: ModuleContext) : ModuleGraph() {
    val @var@Repository: @Class@Repository by lazy { Remote@Class@Repository(ctx.apiClient) }
}
'''

MOCK_FILE = '''package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
@authed_import@import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.@pkg@.@Class@

/** @title@ */
internal fun MockHttpEngine.install@Class@() {
    // TODO(骨架)：换成接近真实的数据，包含超长文字和空字段
    val all = List(45) { i -> @Class@("$i", "@title@ ${i + 1}", "第 ${i + 1} 条的说明文字") }
    route(HttpMethod.GET, "/@path@") { req -> @open@ok(all.pageOf(req))@close@ }
    route(HttpMethod.GET, "/@path@/{id}") { req ->
        @open@all.firstOrNull { it.id == req.path("id") }?.let { ok(it) } ?: fail(40401, "内容不存在")@close@
    }
}
'''

TEST_FILE = '''package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
@mock_import@import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class @Class@Test {
    private fun graph() = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))

    // TODO(骨架)：按真实业务补用例，每个分支一条：成功、为空、参数不合法、接口报错
    @Test
    fun listLoadsAllPages() = runTest {
        val repo = graph()@signin@.@var@.@var@Repository
        val first = repo.list(null, 20).getOrNull()!!
        assertEquals(20, first.items.size)
        val second = repo.list(first.nextKey, 20).getOrNull()!!
        val third = repo.list(second.nextKey, 20).getOrNull()!!
        assertNull(third.nextKey)
        assertEquals(45, (first.items + second.items + third.items).distinctBy { it.id }.size)
    }

    @Test
    fun detailReturnsItemOrBusinessError() = runTest {
        val repo = graph()@signin@.@var@.@var@Repository
        assertEquals("3", repo.detail("3").getOrNull()?.id)
        assertIs<AppError.Business>(repo.detail("not_exist").errorOrNull())
    }

    @Test
    fun networkErrorIsReturnedNotThrown() = runTest {
        val offline = MockHttpEngine().on(null, "/@path@") { MockHttpEngine.networkError() }
        val g = AppGraph(CoreGraph.forTest(httpEngine = offline), AppConfig(useMockApi = false))
        assertIs<AppError.Network>(g.@var@.@var@Repository.list(null, 20).errorOrNull())
    }
}
'''

LIST_PAGE = '''package com.carai.app.ui.@pkg@

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** @title@列表。首屏加载、空、错误重试、下拉刷新、加载更多都由 PagingList 处理，不要自己写 */
@Page(Pages.@CONST@_LIST)
internal class @Class@ListPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val paginator = remember { Paginator(scope, keyOf = { it.id }) { key, size -> graph.@var@.@var@Repository.list(key, size) } }
        LaunchedEffect(Unit) { paginator.refresh() }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("@textId@"), topInset)
            PagingList(
                paginator,
                Modifier.weight(1f),
                key = { it.id },
                contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalSpacing = 12.dp,
            ) { item ->
                // TODO(骨架)：按设计稿排版卡片，组件先到 docs/modules/components.md 里找
                AppCard(onClick = { Router.push(Pages.@CONST@_DETAIL, mapOf("id" to item.id)) }) {
                    TitleText(item.title)
                    HintText(item.description, maxLines = 2)
                }
            }
        }
    }
}
'''

DETAIL_PAGE = '''package com.carai.app.ui.@pkg@

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** @title@详情。参数：id */
@Page(Pages.@CONST@_DETAIL)
internal class @Class@DetailPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val detail = rememberResource(id) { graph.@var@.@var@Repository.detail(id) }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("@textId@_details"), topInset)
            // 加载中 / 失败重试由 StateView 处理
            StateView(detail.loadState, onRetry = detail::reload) {
                val item = detail.value ?: return@StateView
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // TODO(骨架)：按设计稿排版
                    item {
                        AppCard {
                            TitleText(item.title)
                            BodyText(item.description)
                        }
                    }
                }
            }
        }
    }
}
'''

BLANK_PAGE = '''package com.carai.app.ui.@pkg@

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** @title@ */
@Page(Pages.@CONST@)
internal class @Class@Page : AppPage() {
    @Composable
    override fun Content() {
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("@textId@"), topInset)
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // TODO(骨架)：页面内容。表单参考 service/BookingPage.kt，详情参考 mall/ProductDetailPage.kt
                item { AppCard { BodyText(i18n("@textId@")) } }
            }
        }
    }
}
'''


def stop(message):
    print('✗ ' + message)
    sys.exit(1)


def read(f):
    with open(os.path.join(ROOT, f), encoding='utf-8') as h:
        return h.read()


class Plan:
    """先在内存里全部算好，都没问题再一次写入，不会留下改了一半的工程"""

    def __init__(self, values):
        self.values, self.created, self.changed = values, {}, {}

    def fill(self, text):
        return re.sub(r'@(\w+)@', lambda m: self.values.get(m[1], m[0]), text)

    def create(self, path, template):
        path = self.fill(path)
        if os.path.exists(os.path.join(ROOT, path)):
            stop(f'{path} 已存在，换个名称或直接在上面改')
        self.created[path] = self.fill(template)

    def insert(self, path, anchor, text):
        src = self.changed.get(path) or read(path)
        if src.count(anchor) != 1:
            stop(f'{path} 里找不到插入位置「{anchor.strip()}」，请手动登记')
        self.changed[path] = src.replace(anchor, self.fill(text) + anchor)

    def add_texts(self, lang, pkg, items):
        """文案加在本模块那一段的末尾，没有就加在文件末尾"""
        path = f'shared-core/i18n/{lang}.json'
        rows = read(path).rstrip('\n').split('\n')
        same = [i for i, row in enumerate(rows) if row.startswith(f'  "{pkg}_')]
        at = same[-1] if same else len(rows) - 2
        last = not rows[at].endswith(',')
        new = [f'  "{self.values["textId"]}{suffix}": {json.dumps(text, ensure_ascii=False)},' for suffix, text in items]
        rows[at] = rows[at].rstrip(',') + ','
        if last:
            new[-1] = new[-1][:-1]
        rows[at + 1:at + 1] = new if same else [''] + new
        self.changed[path] = '\n'.join(rows) + '\n'

    def write(self):
        for path, text in {**self.created, **self.changed}.items():
            full = os.path.join(ROOT, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            with open(full, 'w', encoding='utf-8', newline='\n') as h:
                h.write(text)
        for p in self.created:
            print('新建  ' + p)
        for p in self.changed:
            print('登记  ' + p)


def add_page(plan, suffix, title, param=''):
    const, name = plan.fill('@CONST@') + suffix.upper(), plan.fill('@name@') + suffix
    src = plan.changed.get(PAGES) or read(PAGES)
    if re.search(rf'const val {const}\b|= "{name}"', src):
        stop(f'页面 {name} 已存在')
    plan.insert(PAGES, '\n    // ---- 开发工具 ----', f'    const val {const} = "{name}"{param}\n')
    requires = ', requires = setOf(LoginRequired)' if plan.values['login'] else ''
    plan.insert(PAGES, '            RouteMeta(Pages.TOOLBOX,', f'            RouteMeta(Pages.{const}, "{title}"{requires}),\n')


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('kind', choices=['feature', 'page'])
    ap.add_argument('name', help='英文小写加下划线，例如 trip_record')
    ap.add_argument('title', help='中文名，例如 行程记录')
    ap.add_argument('--dir', help='page 放在 ui 下的哪个目录，例如 trip')
    ap.add_argument('--login', action='store_true', help='需要登录才能打开')
    a = ap.parse_args()
    if not re.fullmatch(r'[a-z][a-z0-9]*(_[a-z0-9]+)*', a.name):
        stop('名称只能用英文小写、数字和下划线，例如 trip_record')
    if re.search(r'["\\$\n@]', a.title):
        stop('中文名不能包含引号、反斜杠、$、@')
    if a.kind == 'page' and not re.fullmatch(r'[a-z][a-z0-9]*', a.dir or ''):
        stop('page 需要 --dir，例如 --dir trip')
    cls = ''.join(w.capitalize() for w in a.name.split('_'))
    plan = Plan({
        'name': a.name, 'title': a.title, 'Class': cls, 'English': a.name.replace('_', ' ').capitalize(), 'var': cls[0].lower() + cls[1:], 'CONST': a.name.upper(),
        'pkg': a.dir if a.kind == 'page' else a.name.replace('_', ''), 'path': a.name.replace('_', '-') + 's',
        'login': 'y' if a.login else '',
        'open': 'req.authed { ' if a.login else '', 'close': ' }' if a.login else '',
        'authed_import': 'import com.carai.app.domain.api.authed\n' if a.login else '',
        'mock_import': 'import com.carai.app.domain.api.MockApi\n' if a.login else '',
        'signin': '.apply { login("13812345678", MockApi.MOCK_SMS_CODE) }' if a.login else '',
    })
    pkg = plan.values['pkg']
    plan.values['textId'] = a.name if a.kind != 'page' or a.name.startswith(pkg + '_') else f'{pkg}_{a.name}'
    for lang, title, details in (('zh-Hans', a.title, a.title + '详情'), ('en', plan.values['English'], plan.values['English'] + ' details')):
        plan.add_texts(lang, pkg, [('', title)] + ([('_details', details)] if a.kind != 'page' else []))
    if a.kind == 'page':
        plan.create(UI + '@pkg@/@Class@Page.kt', BLANK_PAGE)
        add_page(plan, '', a.title)
        preview = a.name
    else:
        for root, _, files in os.walk(os.path.join(ROOT, DOMAIN)):
            for f in files:
                with open(os.path.join(root, f), encoding='utf-8') as h:
                    if re.search(rf'\b(class|interface|object) {cls}(Repository)?\b', h.read()):
                        stop(f'domain 里已经有 {cls}（{f}），换个名称，或在已有的业务上扩展')
        plan.create(DOMAIN + '@pkg@/@Class@.kt', MODEL)
        plan.create(DOMAIN + 'api/mock/@Class@Mock.kt', MOCK_FILE)
        plan.create(TEST + '@Class@Test.kt', TEST_FILE)
        plan.create(UI + '@pkg@/@Class@ListPage.kt', LIST_PAGE)
        plan.create(UI + '@pkg@/@Class@DetailPage.kt', DETAIL_PAGE)
        plan.insert(MOCK, 'import kotlinx.serialization.serializer\n', 'import com.carai.app.domain.api.mock.install@Class@\n')
        plan.insert(MOCK, '        group("app") ', '        group("@name@") { install@Class@() } // @title@\n')
        if re.search(rf"\b(val|fun) {plan.values['var']}\b", read(GRAPH)):
            stop(f"AppGraph 里已经有 {plan.values['var']}，换个名称")
        plan.create(DOMAIN + '@pkg@/@Class@Graph.kt', GRAPH_FILE)
        plan.insert(GRAPH, 'import com.carai.app.domain.vehicle.CarGraph\n', 'import com.carai.app.domain.@pkg@.@Class@Graph\n')
        plan.insert(GRAPH, '\n    /** 助手技能按这个顺序登记', '    val @var@ by lazy { @Class@Graph(ctx) }\n')
        plan.insert(GRAPH, ') }\n\n    /** 车库 / 车况 / 控车：', ', @var@')
        add_page(plan, '_list', a.title)
        add_page(plan, '_detail', a.title + '详情', '  // id')
        preview = f"{a.name}_list' '{a.name}_detail?id=3"
    plan.write()
    print(f"""
接下来：
  1. 搜索「TODO(骨架)」，按注释改完并删掉标记
  2. 还没有入口：在合适的页面加 Router.push(Pages.…)
  3. 单测      ./gradlew :shared-domain:jvmTest
  4. 看界面    scripts/preview.sh '{preview}'     （再加 THEME=dark、SIZE=890x626 各看一次）
  5. 提交前    scripts/verify.sh""")


main()
