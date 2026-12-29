import numpy as np, torch
from ortak import *
import egit_net as E
net=E.Net(); net.load_state_dict(torch.load("model.pt")); net.eval(); R={}; rows=[l.split("|") for l in open("list.txt").read().split("\n") if l]
def score(f):
    x=load(f); x=np.concatenate([np.zeros(0,np.float32),x,np.zeros(8000,np.float32)]); e=stream(amplify(x)); i=np.arange(len(e)-15)[:,None]+np.arange(16)
    with torch.no_grad(): return torch.sigmoid(net(torch.from_numpy(e[i].astype(np.float32)))).numpy()
def events(s,t,pat):
    a=s.max(1)>t; n=0; run=0; hold=0
    for v in a:
        hold-=1; run=run+1 if v else 0
        if run>=pat and hold<=0: n+=1; hold=25
    return n
S=[(g,score(f),f) for f,g in rows]
H=lambda s: len(s)*.08/3600
for pat in (1,2,3):
    for t in (.3,.5,.7,.85,.95,.98):
        r={}
        for g,s,f in S: v=r.setdefault(g,[0,0,0,0.]); n=events(s,t,pat); v[0]+=n>0; v[1]+=1; v[2]+=n; v[3]+=H(s)
        print(f"YENI {pat} {t}",{g:(f"{v[2]}/{v[3]:.1f}sa" if g.startswith("uzun") else f"{v[0]}/{v[1]}") for g,v in sorted(r.items())})
for g,s,f in S:
    if g.startswith("konuşma 1") and s.max()>.5: print("YENI yanlış",f,s.max())
