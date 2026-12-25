"""Final choice for each topic: the ranking, at most a few of each person, and nothing said twice."""
import json,re,glob,pickle,os,numpy as np,warnings; warnings.filterwarnings('ignore')
from sklearn.linear_model import LogisticRegression
z=np.load('emb.npz',allow_pickle=True); V=z['v'].astype('float32'); I={t:i for i,t in enumerate(z['t'])}
d,t=pickle.load(open('dup.pkl','rb')); k=lambda s:re.sub(r'[^a-z]','',s.lower())
lab={}
for n in glob.glob('good*.txt'):
    i=re.search(r'\d+',n).group(); good=set(map(int,open(n).read().split()))
    for j,l in enumerate(open(f'sample{i}.tsv')): lab[l.rstrip('\n').split('\t')[1]]=j in good
R={os.path.basename(f)[:-4]:[l.rstrip('\n').split('\t') for l in open(f)] for f in sorted(glob.glob('cand2/*.tsv'))}
dup=[r[1] for v in R.values() for r in v if k(r[1]) in t and r[1] not in lab and float(r[0])>4]
L=[x for x in lab if x in I]; X=V[[I[x] for x in L+dup]]; y=[int(lab[x]) for x in L]+[1]*len(dup); w=[1]*len(L)+[.25]*len(dup)
m=LogisticRegression(C=1.5,max_iter=500).fit(X,y,sample_weight=w); pickle.dump(m,open('m.pkl','wb'))
def work(s):
    s=re.sub(r'\{\{.*|<.*?>|https?\S*|\bISBN.*','',s); s=re.sub(r'\s+',' ',s).strip(' .,;:–-"“”\'()')
    s=re.sub(r'^(?:As )?(?:quoted|cited|said|stated|reported) (?:in|by)[: ]+','quoted in ',s,flags=re.I)
    if len(s)>80:
        c=[i for i in (s.rfind(x,20,80) for x in (', ','; ',' (',' - ',' – ','. ')) if i>0]; s=s[:max(c)] if c else s[:s.rfind(' ',0,78)]
    s=s.strip(' .,;:–-(“"'); 
    if s.count('(')>s.count(')'): s=s+')' if len(s)<76 else s[:s.rfind('(')].strip()
    return s[:1].upper()+s[1:]
WEAK=re.compile(r'attributed|misattrib|unsourced|unknown|disputed|apocryph|citation needed|not found|no source|often quoted|commonly quoted|^p\.? ?\d|brainyquote|goodreads|azquotes|sometimes misquoted|paraphras',re.I)
ODD=re.compile(r"\s’[A-Z]|[a-z][A-Z]|\b(ain’t|gonna|wanna|gotta|kinda|y’all|um|uh|you know\?|lebensunwertes|yoga|asanas|bitch|babies in this|tequila)\b|\bPunk:|^\w+: |[A-Z]{4,}")
FLOOR=dict(tech=.2,sport=.27)
CAP=dict(philosophers=34,tech=22,sport=16,business=16,writers=9,science=14,artists=14,film=12,leaders=14,africa=9,faith=14)
os.makedirs('out',exist_ok=True); used=set()
for n in ('tech','sport','philosophers','business','film','artists','leaders','science','faith','africa','writers'):
    v=[r for r in R[n] if lab.get(r[1],True) and not WEAK.search(r[3]) and not ODD.search(r[1]) and r[1] in I]
    p=m.predict_proba(V[[I[r[1]] for r in v]])[:,1]
    v=sorted([(float(a)+.012*min(10,float(r[0]))+(.10 if k(r[1]) in d else 0)+(1 if r[1] in lab else 0),*r[1:]) for a,r in zip(p,v)],reverse=True)
    out=[]; who={}; E=np.zeros((0,V.shape[1]),'float32')
    for s,x,a,src in v:
        ws=work(src)
        if len(out)>=700 or s<FLOOR.get(n,.3) or len(ws)<3 or not re.search('[A-Za-z]',ws) or who.get(a,0)>=CAP[n] or k(x) in used: continue
        e=V[I[x]]
        if len(E) and float((E@e).max())>.93: continue
        E=np.r_[E,e[None]]; out.append((s,x,a,ws)); who[a]=who.get(a,0)+1; used.add(k(x))
    open(f'out/{n}.tsv','w').writelines('\t'.join([f'{s:.2f}',x,a,ws])+'\n' for s,x,a,ws in out)
    print(n,len(out),len(who),'people',[round(out[min(i,len(out)-1)][0],2) for i in (100,300,500,650,699)])
