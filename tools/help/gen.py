# Writes app/src/main/res/values{,-de}/strings_help.xml from en.md and de.md (run after editing them).
import sys,re
def esc(s):
    s=s.replace('\\','\\\\').replace('&','&amp;').replace('<','&lt;').replace('>','&gt;').replace("'","\\'").replace('"','\\"').replace('\n','\\n')
    if s[:1] in '@?': s='\\'+s
    return s
def gen(md, out, extra):
    groups=[];topics=[]
    cur=None
    for line in open(md).read().splitlines():
        if line.startswith('# group '):
            i,n=[x.strip() for x in line[8:].split('|',1)]; groups.append((i,n))
        elif line.startswith('## '):
            i,n=[x.strip() for x in line[3:].split('|',1)]; cur=[i,[n]]; topics.append(cur)
        elif cur and line.strip(): cur[1].append(line)
    o=['<?xml version="1.0" encoding="utf-8"?>','<!-- The help topics (Help screen). Each topic: title, "group:", "see:", "> summary", "1. steps", "- good to know"; **bold** = a button. -->','<resources>']
    o+=['    <string name="%s">%s</string>'%(k,esc(v)) for k,v in extra]
    for i,n in groups: o.append('    <string name="hlp_g_%s">%s</string>'%(i,esc(n)))
    for i,body in topics: o.append('    <string name="hlp_t_%s">%s</string>'%(i,esc('\n'.join(body))))
    o.append('</resources>')
    open(out,'w').write('\n'.join(o)+'\n')
    return [g for g,_ in groups],[t for t,_ in topics]
import os
R=os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'app', 'src', 'main', 'res') + os.sep
en=[('hlp_title','Help'),('hlp_open','Help'),('hlp_search','Search the help'),('hlp_good_to_know','Good to know'),('hlp_see_also','See also'),('hlp_none','Nothing found. Try other words.'),('hlp_topics','Help topics'),('hlp_topics_summary','Short answers for every part of CastApp, in English and German')]
de=[('hlp_title','Hilfe'),('hlp_open','Hilfe'),('hlp_search','Hilfe durchsuchen'),('hlp_good_to_know','Gut zu wissen'),('hlp_see_also','Siehe auch'),('hlp_none','Nichts gefunden. Probier andere Wörter.'),('hlp_topics','Hilfethemen'),('hlp_topics_summary','Kurze Antworten zu jedem Teil von CastApp, auf Deutsch und Englisch')]
a=gen(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'en.md'),R+'values/strings_help.xml',en); b=gen(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'de.md'),R+'values-de/strings_help.xml',de)
assert a==b,(a,b); print(a)
