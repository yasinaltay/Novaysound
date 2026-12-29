import numpy as np, onnxruntime as ort, soundfile as sf, subprocess, os
SR=16000; WIN=32000
_o=ort.SessionOptions(); _o.intra_op_num_threads=int(os.environ.get("THR","4"))
mel_s=ort.InferenceSession("cache/melspectrogram.onnx",_o); emb_s=ort.InferenceSession("cache/embedding_model.onnx",_o)
mi=mel_s.get_inputs()[0].name; ei=emb_s.get_inputs()[0].name
def mel(x): # [B,N] int16 ölçekli float -> [B,T,32]
    y=mel_s.run(None,{mi:x.astype(np.float32)})[0]; return y.reshape(len(x),-1,32)/10+2
def emb(w): # [K,76,32]
    out=[emb_s.run(None,{ei:w[i:i+512,:,:,None].astype(np.float32)})[0].reshape(-1,96) for i in range(0,len(w),512)]
    return np.concatenate(out)
def clips(x): # [B,32000] -> [B,16,96]
    r=[]
    for i in range(0,len(x),64):
        m=np.concatenate([mel(c[None]) for c in x[i:i+64]]); k=np.stack([m[:,j*8:j*8+76] for j in range(16)],1)
        r.append(emb(k.reshape(-1,76,32)).reshape(-1,16,96))
    return np.concatenate(r).astype(np.float16)
def stream(x): # uzun ses -> [K,96], 80 ms adım
    r=[]; L=SR*60
    for i in range(0,max(1,len(x)-13000),L):
        m=mel(x[None,i:i+L+76*160-8*160+480])[0]; n=(len(m)-76)//8+1
        if n<1: continue
        r.append(emb(np.stack([m[j*8:j*8+76] for j in range(min(n,L//1280))])))
    return np.concatenate(r).astype(np.float16) if r else np.zeros((0,96),np.float16)
def load(p):
    x,sr=sf.read(p,dtype="float32",always_2d=True); x=x.mean(1)
    if sr!=SR:
        from scipy.signal import resample_poly; from math import gcd
        g=gcd(sr,SR); x=resample_poly(x,SR//g,sr//g)
    return (x*32767).astype(np.float32)
def amplify(x): # uygulamadakiyle aynı
    out=np.empty_like(x); loud=150.
    for i in range(0,len(x),1600):
        s=x[i:i+1600]; loud=max(float(np.abs(s).max()),loud*.985,150.); out[i:i+1600]=np.clip(s*max(1,9000/loud),-32768,32767)
    return out
