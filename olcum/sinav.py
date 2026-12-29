# Sınav sesleri: eğitimde hiç kullanılmayan ses motorları (edge-tts, gtts)
import subprocess,os,pickle,random,numpy as np,soundfile as sf
from concurrent.futures import ThreadPoolExecutor
os.environ["THR"]="1"
from ortak import load,SR
C=["","tarkan çal","sezen aksu gülümse çal","sonraki şarkı","önceki şarkı","dur","devam et","sesi aç","sesi kıs","bunu beğendim"]
N="bugün hava çok güzel haydi dışarı çıkalım|hey ne var ne yok|hayır ona söyleme yarın gelecek|hey oğlum buraya gel|ne olay ama|her akşam aynı şey oluyor|bir sonraki şarkıyı bekliyorum|hey ahmet nasılsın|ay ne güzel bir şarkı bu|hey dur bakalım nereye gidiyorsun|hey ne yapıyorsun sen|müziğin sesi çok açık|normal bir gün geçirdim|numarayı aldın mı|zeynep ne zaman gelecek|kapıyı aç lütfen|hey sen de mi geldin|hey ne olur kapıyı aç|akşama ne yemek yapalım|navigasyon sağa dön diyor|hey nerede kaldın telefonu aç|otobanda trafik var mı acaba|hey müziği kim açtı|iki yüz metre sonra sola dönün|bu müzik çok güzel|hey nuray nasılsın".split("|")
V=[("A0","tr-TR-AhmetNeural","+0%","+0Hz"),("A1","tr-TR-AhmetNeural","+20%","-25Hz"),("A2","tr-TR-AhmetNeural","-10%","+25Hz"),("E0","tr-TR-EmelNeural","+0%","+0Hz"),("E1","tr-TR-EmelNeural","+20%","+20Hz"),("E2","tr-TR-EmelNeural","-10%","-30Hz"),("G","gtts","","")]
os.makedirs("w",exist_ok=True); T=pickle.load(open("cache/test.pkl","rb")); J=[]
for v in V:
    for w,k in (("hey novay","novay"),("hey müzik","müzik")):
        for j,c in enumerate(C): J.append((v,f"{v[0]}_{k[0]}{j}",(w+" "+c).strip(),k))
    for j,c in enumerate(N): J.append((v,f"{v[0]}_x{j}",c,"konuşma"))
music=[load(f)[SR*5:SR*25] for f in T["mus"] if os.path.getsize(f)>SR*2*30][:30]
def run(a):
    i,(v,n,t,g)=a; rg=np.random.default_rng(i)
    for _ in range(4):
        cmd=["gtts-cli","-l","tr",t,"-o",f"w/{n}.mp3"] if v[1]=="gtts" else ["edge-tts","-v",v[1],"--rate="+v[2],"--pitch="+v[3],"-t",t,"--write-media",f"w/{n}.mp3"]
        if subprocess.run(cmd,capture_output=True).returncode==0 and os.path.getsize(f"w/{n}.mp3")>0: break
    else: return []
    subprocess.run(["ffmpeg","-y","-loglevel","error","-i",f"w/{n}.mp3","-af","aresample=16000,loudnorm=I=-20:TP=-3,aresample=16000,aecho=0.9:0.6:23|47|71:0.35|0.22|0.12,adelay=2200,apad=pad_dur=1","-ac","1","-ar","16000",f"w/{n}.wav"],check=True)
    x=load(f"w/{n}.wav"); sp=x[SR*2:]; r=np.sqrt((sp[np.abs(sp)>200]**2).mean()); out=[]
    for k,db,snr in (("1 normal",0,None),("2 kısık",-20,None),("3 çok kısık",-30,None),("4 en kısık",-38,None),("5 müzik 15dB",-10,15),("6 müzik 8dB",-10,8),("7 müzik 3dB",-10,3)):
        y=x*10**(db/20)+rg.standard_normal(len(x))*8
        if snr is not None: m=np.resize(music[i%len(music)],len(x)); y=y+m*(r*10**(db/20)/np.sqrt((m**2).mean()+1))*10**(-snr/20)
        o=f"w/{n}_{k[0]}.wav"; sf.write(o,np.clip(y,-32768,32767).astype(np.int16),SR,subtype="PCM_16"); out.append(f"{o}|{g} {k}")
    return out
with ThreadPoolExecutor(8) as p: L=[y for r in p.map(run,enumerate(J)) for y in r]
print("SINAV dosya",len(L),"/",len(J)*7)
# Uzun: Türkçe konuşma ve müzik
def long(files,name,cap):
    b=[];h=0;k=0
    for f in files:
        x=load(f)[:SR*600]; b.append(x*rng.uniform(.05,1)); h+=len(x)
        if sum(map(len,b))>SR*600: o=f"w/{name}{k}.wav"; sf.write(o,np.clip(np.concatenate(b),-32768,32767).astype(np.int16),SR,subtype="PCM_16"); L.append(f"{o}|uzun {name}"); b=[]; k+=1
        if h>cap*3600*SR: break
rng=np.random.default_rng(9); long(T["tr"],"konuşma",4.5); long(T["mus"],"müzik",4)
open("list.txt","w").write("\n".join(L))
