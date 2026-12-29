# Ortam (oda yankısı, gürültü, müzik, farklı ses düzeyi) ekleyip özellik çıkar
import numpy as np, pickle, glob, random, os, time
from scipy.signal import fftconvolve, lfilter, butter
from ortak import *
random.seed(3); rg=np.random.default_rng(3)
R=[y for f in sorted(glob.glob("tts/**/*.pkl",recursive=True)) for y in pickle.load(open(f,"rb"))]; by={}
for a,x in R: by.setdefault(a,[]).append(x.astype(np.float32))
mus=sorted(glob.glob("cache/musan/music/**/*.wav",recursive=True)); noi=sorted(glob.glob("cache/musan/noise/**/*.wav",recursive=True)); spe=sorted(glob.glob("cache/musan/speech/**/*.wav",recursive=True)); tr=sorted(glob.glob("cache/TR/**/*.flac",recursive=True)+glob.glob("cache/TR/**/*.wav",recursive=True))
for l in (mus,noi,spe,tr): random.shuffle(l)
print("DOSYA müzik",len(mus),"gürültü",len(noi),"konuşma",len(spe),"türkçe",len(tr),flush=True)
test=dict(mus=mus[:len(mus)//8],tr=tr[:len(tr)//2]); mus=mus[len(mus)//8:]; tr=tr[len(tr)//2:]
import shutil; os.makedirs("cache/test",exist_ok=True)
for k in test: test[k]=[shutil.copy(f,f"cache/test/{k}_{i}_{os.path.basename(f)}") for i,f in enumerate(test[k])]
pickle.dump(test,open("cache/test.pkl","wb"))
bank=[np.concatenate([load(f)[:SR*60] for f in l]) for l in (mus[:250],noi[:500],tr[:900])]
def cut(b,n): i=rg.integers(0,len(b)-n); return b[i:i+n]
def rir():
    rt=rg.uniform(.08,.6); n=int(rt*SR); h=rg.standard_normal(n)*np.exp(-6.9*np.arange(n)/n)*10**(rg.uniform(-28,-12)/20); h[0]=1; return h.astype(np.float32)
def rms(x): return float(np.sqrt((x*x).mean())+1e-6)
def scene(fg):
    r=rms(fg[np.abs(fg)>0]) if (np.abs(fg)>0).any() else 1000.
    if rg.random()<.7: fg=fftconvolve(fg,rir())[:WIN]
    if rg.random()<.35:
        b,a=butter(1,[rg.uniform(60,300)/8000,rg.uniform(2500,7500)/8000],"band"); fg=lfilter(b,a,fg)
    q=rg.random()
    if q<.45: b=cut(bank[0],WIN); s=rg.uniform(0,22)
    elif q<.75: b=cut(bank[1],WIN); s=rg.uniform(2,25)
    elif q<.85: b=cut(bank[2],WIN); s=rg.uniform(8,25)
    else: b=rg.standard_normal(WIN); s=rg.uniform(12,45)
    x=fg+b*(r/rms(b))*10**(-s/20)
    return np.clip(np.round(x/np.abs(x).max()*np.exp(rg.uniform(np.log(1500),np.log(28000)))),-32768,32767).astype(np.float32)
def pos(x):
    end=WIN-int(rg.uniform(.0,.32)*SR); o=np.zeros(WIN,np.float32); x=x*rg.uniform(.5,1)
    s=max(0,end-len(x)); o[s:end]=x[-(end-s):]
    if rg.random()<.65:
        g=int(rg.choice([rg.uniform(0,.06),rg.uniform(0,.35)])*SR); c=random.choice(by["c"]); a=end+g
        if a<WIN: c=c[:WIN-a]; o[a:a+len(c)]+=c*rg.uniform(.6,1)
    if s>2000 and rg.random()<.3:
        c=random.choice(by["x"]+by["c"]); a=max(0,s-int(rg.uniform(.05,.5)*SR)); k=min(a,len(c))
        if k: o[a-k:a]+=c[-k:]*rg.uniform(.4,1)
    return o
def neg(x):
    o=np.zeros(WIN,np.float32); a=int(rg.integers(-len(x)//2,WIN-len(x)//3)); s=max(0,-a); a=max(0,a); y=x[s:s+WIN-a]; o[a:a+len(y)]=y
    if rg.random()<.5:
        c=random.choice(by["c"]+by["x"]); b=a+len(y)+int(rg.uniform(0,.3)*SR)
        if b<WIN: c=c[:WIN-b]; o[b:b+len(c)]+=c
    return o
def part(x): # söz yarım: henüz uyanmamalı
    o=np.zeros(WIN,np.float32); k=int(len(x)*rg.uniform(.3,.72)); o[WIN-k:]=x[:k]; return o
t=time.time(); F={}
for lab,fn,src,n in (("m",pos,"m",5),("n",pos,"n",5),("x",neg,"x",5),("pm",part,"m",1),("pn",part,"n",1)):
    xs=[x for x in by[src] for _ in range(n)]; F[lab]=np.concatenate([clips(np.stack([scene(fn(x)) for x in xs[i:i+1024]])) for i in range(0,len(xs),1024)]); print("OZELLIK",lab,F[lab].shape,round(time.time()-t),flush=True)
def longs(files,cap,aug):
    r=[]; h=0
    for f in files:
        x=load(f)[:SR*600]
        if len(x)<WIN: continue
        if aug and rg.random()<.5:
            b=cut(bank[0],len(x)) if len(x)<len(bank[0]) else 0; x=x+b*(rms(x)/3000)*rg.uniform(.05,.6)
        x=np.clip(x/max(1,np.abs(x).max())*np.exp(rg.uniform(np.log(3000),np.log(28000))),-32768,32767); r.append(stream(x)); h+=len(x)/SR/3600
        if h>cap: break
    return np.concatenate(r),h
# Kısa konuşma dosyaları birleştirilir
def joined(files,k=20):
    for i in range(0,len(files),k): yield np.concatenate([load(f) for f in files[i:i+k]])
for name,fs,cap in (("L_mus",mus,30),("L_noi",noi,6),("L_spe",spe,20)):
    F[name],h=longs(fs,cap,name=="L_spe"); print("OZELLIK",name,F[name].shape,round(h,1),"saat",round(time.time()-t),flush=True)
r=[]
for rep in range(2):
    for x in joined(tr):
        if rep: x=x+cut(bank[0],len(x))*rg.uniform(.05,.5)
        r.append(stream(np.clip(x/np.abs(x).max()*np.exp(rg.uniform(np.log(3000),np.log(28000))),-32768,32767)))
F["L_tr"]=np.concatenate(r); print("OZELLIK L_tr",F["L_tr"].shape,flush=True)
np.savez("cache/ozellik.npz",**F)
