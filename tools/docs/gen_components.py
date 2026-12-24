"""从工具箱目录（toolbox/catalog/*.kt）生成 docs/modules/components.md 的「组件一览」。用法：python3 tools/docs/gen_components.py（加 --check 只检查是否过期，不写文件）"""
import glob
import os
import re
import sys
import textwrap

ROOT = os.path.dirname(os.path.abspath(__file__)) + '/../../'
D = ROOT + 'shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui/toolbox/catalog/'
src={f:open(f, encoding='utf-8').read() for f in sorted(glob.glob(D+'*.kt'))}
STR=r'"((?:[^"\\]|\\.)*)"'
def parse(text):
    o=[]
    for m in re.finditer(r'ComponentDemo\(\s*'+STR+r',\s*'+STR+r',\s*'+STR+r',\s*AppIcons\.\w+,\s*'+STR,text):
        rest=text[m.end():]; n=re.search(r'\bComponentDemo\(',rest); rest=rest[:n.start() if n else None]
        c=re.match(r',\s*(?:code\s*=\s*)?"""(.*?)"""',rest,re.S); code=''
        if c: code=textwrap.dedent(c[1].strip('\n')).rstrip()
        else:
            c=re.search(r'code\s*=\s*((?:'+STR+r'\s*\+?\s*)+)',rest)
            if c: code=''.join(x for x in re.findall(STR,c[1])).replace('\\n','\n').replace('\\"','"').replace('\\$','$')
        o.append((m[1],m[2],m[3],m[4],code))
    return o
out=[]; total=0
# 每个 group 由 DemoGroup("标题", listOf(...)) 定义；其它文件里的演示列表按变量名并入
for order in ['foundationDemos','navigationDemos','inputDemos','displayDemos','feedbackDemos','containerDemos','mediaDemos','motionDemos']:
    for f,t in src.items():
        m=re.search(r'val '+order+r'\b[^\n]*',t)
        if m: 
            title=re.search(r'DemoGroup\(\s*'+STR,t[m.start():]); body=t[m.start():]
            nx=re.search(r'\n(internal|private) (val|fun)|\n@Composable',body[10:]); seg=body[:nx.start()+10] if nx else body
            items=parse(seg)
            for v in re.findall(r'\b(\w+Demos?)\b(?!\()',seg)[1:]:
                for t2 in src.values():
                    m2=re.search(r'val '+v+r'\b',t2)
                    if m2:
                        b=t2[m2.start():]; nx=re.search(r'\n(internal|private) (val|fun)|\n@Composable',b[10:]); items+=parse(b[:nx.start()+10] if nx else b)
            total+=len(items); out.append((title[1],items))
cat=[]
for t,items in out:
    cat.append(f'\n## {t}\n| 组件 | 说明 | 演示 id |\n|---|---|---|')
    esc=lambda x:x.replace('|','\\|')
    for i,n,e,s,c in items: cat.append(f'| **{esc(n)}** `{esc(e)}` | {esc(s)} | `{i}` |')
    cat.append('\n<details><summary>示例代码</summary>\n\n```kotlin')
    cat.append('\n\n'.join(f'// {n}\n{c}' for i,n,e,s,c in items if c)); cat.append('```\n</details>')
block='\n'.join(cat).strip()
p = ROOT + 'docs/modules/components.md'
s=open(p, encoding='utf-8').read()
a, b = '<!-- catalog:start -->','<!-- catalog:end -->'
new = s[:s.index(a)+len(a)]+'\n'+block+'\n'+s[s.index(b):]
if '--check' in sys.argv:
    sys.exit(new != s)
with open(p, 'w', encoding='utf-8', newline='\n') as h:
    h.write(new)
print(f'{total} 个组件')
