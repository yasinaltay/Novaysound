import torch, torch.nn as nn
class Net(nn.Module):
    def __init__(s,h=96):
        super().__init__(); s.a=nn.Linear(1536,h); s.n1=nn.LayerNorm(h); s.b=nn.Linear(h,h); s.n2=nn.LayerNorm(h); s.c=nn.Linear(h,2); s.d=nn.Dropout(.2)
    def forward(s,x): x=s.d(torch.relu(s.n1(s.a(x.flatten(1))))); x=s.d(torch.relu(s.n2(s.b(x)))); return s.c(x)
