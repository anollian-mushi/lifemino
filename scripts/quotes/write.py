import json,random,re,os,shutil
from seeds import Q as SQ,B as SB
OUT='/home/user/lifemino/app/src/main/assets/quotes/'; random.seed(20270101)
def order(rows):
    # The best ones first, mixed within blocks, so that a topic opens with its strongest quotations.
    r=[]; 
    for i in range(0,len(rows),180): b=rows[i:i+180]; random.shuffle(b); r+=b
    return r
Q={tuple(k):v for k,v in json.load(open('q.json'))}; B={tuple(k):v for k,v in json.load(open('b.json'))}
AR={}
for l in open('../prayers/quran-ar.txt',encoding='utf-8'):
    p=l.rstrip('\n').split('|')
    if len(p)==3: AR[(int(p[0]),int(p[1]))]=p[2]
assert len(AR)==6236
seen=[]; 
for x in [k for k in SQ]+open('qgood.txt').read().split():
    k=tuple(map(int,x.split(':')))
    if k in Q and k not in seen and len(Q[k])<=300: seen.append(k)
def q(k):
    ar=AR[k]
    # Tanzil's file begins every chapter with the opening words; they are not a part of the first verse.
    b=AR[(1,1)]+' '
    if k[1]==1 and k[0]>1 and ar.startswith(b): ar=ar[len(b):]
    return (re.sub(r'[\s,;-]+$','',Q[k]),f'Quran {k[0]}:{k[1]}','translated by Marmaduke Pickthall',ar)
rows=order([q(k) for k in seen]); open(OUT+'quran.tsv','w').writelines('\t'.join(r)+'\n' for r in rows); print('quran',len(rows))
NAME={'Ecclesiasticus':'Sirach','Isaias':'Isaiah','Jeremias':'Jeremiah','Tobias':'Tobit','Micheas':'Micah','Habacuc':'Habakkuk','Sophonias':'Zephaniah','Josue':'Joshua','Apocalypse':'Revelation','1 Kings':'1 Samuel','2 Paralipomenon':'2 Chronicles'}
def usual(n): return n if n<10 or n>146 else None if n in(113,114,115) else n+1
def ref(k):
    b,c,v=k
    if b=='Psalms': u=usual(c); return f'Psalm {c}:{v}' if u==c else f'Psalm {c}:{v} ({u} in most Bibles)' if u else f'Psalm {c}:{v}'
    return f'{NAME[b]} {c}:{v}' if b in NAME else f'{b} {c}:{v}'
drop=set(map(int,"22 34 47 50 53 58 76 77 88 91 92 97 100 105 107 109 113 117 118 121 129 130 133 135 144 148 151 155 157 159 161 163 167 169 174 175 177 180 182 189 191 194 197 201 205 210 212 213 216 219 220 224 229 231 233 235 236 237 239 242 245 247 250 251 257 258 259 261 264 265 266 267 269 272 276 281".split()))
S=[(b,*map(int,r.split(':'))) for b,l in SB.items() for r in l.split()]; good=[k for k in S if k in B and k!=('Psalms',50,12) and len(B[k])<=300]; ext=[]; n=0
for k,v in json.load(open('bible.json')):
    if tuple(k) in S: continue
    n+=1
    if n<=280 and n not in drop: ext.append(tuple(k))
def clean(t):
    t=re.sub(r'^(?:Alleluia\. |Unto the end[^.]*\. |(?:A|The) (?:psalm|canticle|gradual canticle|song)[^.]*\. |(?:For|Of) David[^.]*\. |Praise,? for David\. )+','',t)
    return t.replace("'", '’').replace('  ',' ')
def cap(t): return t[0].upper()+t[1:]
rows=order([(cap(clean(B[k])),ref(k),'Douay-Rheims Bible') for k in good]+[(cap(clean(B[k])),ref(k),'Douay-Rheims Bible') for k in ext])
u=[];s=set()
for r in rows:
    if r[0].lower() not in s: s.add(r[0].lower()); u.append(r)
open(OUT+'bible.tsv','w').writelines('\t'.join(r)+'\n' for r in u); print('bible',len(u),'missing',[k for k in S if k not in B][:9])
for t in 'philosophers science business tech film writers leaders artists sport africa faith'.split():
    rows=[l.rstrip('\n').split('\t')[1:] for l in open(f'out/{t}.tsv')]; rows=[r for r in rows if len(r)==3]
    open(OUT+t+'.tsv','w').writelines('\t'.join(r)+'\n' for r in order(rows)); print(t,len(rows),end='; ')

assert sum(r[0].startswith('A psalm') for r in u)==0; ks={tuple(k):0 for k in seen}; print('basmala left',sum(q(k)[3].startswith(AR[(1,1)]) for k in seen))
