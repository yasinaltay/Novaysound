import numpy as np, torch, torch.nn as nn, struct, time
torch.manual_seed(1); rg=np.random.default_rng(1); F=np.load("cache/ozellik.npz"); F={k:F[k] for k in F.files}
class Net(nn.Module):
    def __init__(s,h=96):
        super().__init__(); s.a=nn.Linear(1536,h); s.n1=nn.LayerNorm(h); s.b=nn.Linear(h,h); s.n2=nn.LayerNorm(h); s.c=nn.Linear(h,2); s.d=nn.Dropout(.2)
    def forward(s,x): x=s.d(torch.relu(s.n1(s.a(x.flatten(1))))); x=s.d(torch.relu(s.n2(s.b(x)))); return s.c(x)
net=Net(); L=np.concatenate([F[k] for k in F if k.startswith("L_")]); S=np.concatenate([F["x"],F["pm"],F["pn"]])
def win(i): return L[i[:,None]+np.arange(16)]
N=len(L)-16; hardL=np.zeros(0,int); hardS=np.zeros(0,int); T=lambda a: torch.from_numpy(a.astype(np.float32))
opt=torch.optim.AdamW(net.parameters(),1e-3,weight_decay=1e-2); STEPS=9000; sch=torch.optim.lr_scheduler.OneCycleLR(opt,2e-3,total_steps=STEPS); t=time.time()
def mine():
    global hardL,hardS
    net.eval()
    with torch.no_grad():
        sc=np.concatenate([net(T(win(np.arange(i,min(i+8192,N))))).amax(1).numpy() for i in range(0,N,8192)])
        ss=np.concatenate([net(T(S[i:i+8192])).amax(1).numpy() for i in range(0,len(S),8192)])
    hardL=np.argsort(-sc)[:40000]; hardS=np.argsort(-ss)[:8000]; net.train()
    print("EGITIM yanlış>0.5:",(sc>0).sum(),"/",N,"kısa",(ss>0).sum(),"/",len(ss),flush=True)
for st in range(STEPS):
    if st in (1500,3000,4500,6000,7500): mine()
    p=[F["m"][rg.integers(0,len(F["m"]),256)],F["n"][rg.integers(0,len(F["n"]),256)]]
    q=[win(rg.integers(0,N,768)),S[rg.integers(0,len(S),384)]]
    if len(hardL): q+=[win(rg.choice(hardL,384)),S[rg.choice(hardS,192)]]
    q=np.concatenate(q); x=T(np.concatenate(p+[q])); y=torch.zeros(len(x),2); y[:256,0]=1; y[256:512,1]=1
    w=torch.ones(len(x),2); w[512:]=1+6*st/STEPS
    loss=(nn.functional.binary_cross_entropy_with_logits(net(x),y,reduction="none")*w).mean(); opt.zero_grad(); loss.backward(); opt.step(); sch.step()
    if st%1000==0: print("EGITIM",st,round(loss.item(),4),round(time.time()-t),flush=True)
net.eval(); mine()
with open("model.bin","wb") as f: # sıra: a,n1,b,n2,c (ağırlık, sapma) küçük uçlu float32
    for m in (net.a,net.n1,net.b,net.n2,net.c): f.write(m.weight.detach().numpy().astype("<f4").tobytes()); f.write(m.bias.detach().numpy().astype("<f4").tobytes())
torch.save(net.state_dict(),"model.pt"); print("EGITIM model.bin yazıldı")
