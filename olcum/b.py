import subprocess,os,itertools
from concurrent.futures import ThreadPoolExecutor
C={"tarkan çal":"Play:tark","sezen aksu gülümse çal":"Play:seze","tarkandan kuzu kuzu çal":"Play:tark","sonraki şarkı":"Next","önceki şarkı":"Previous","durdur":"Pause","dur":"Pause","devam et":"Resume","sesi aç":"Louder","sesi kıs":"Quieter","bunu beğendim":"Like"}
N=["bugün hava çok güzel haydi dışarı çıkalım","hey ne var ne yok","hayır ona söyleme yarın gelecek","hey oğlum buraya gel","ne olay ama","her akşam aynı şey oluyor","bir sonraki şarkıyı bekliyorum","hey ahmet nasılsın","ay ne güzel bir şarkı bu","hey dur bakalım nereye gidiyorsun","hey ne yapıyorsun sen","müziğin sesi çok açık","normal bir gün geçirdim","numarayı aldın mı","zeynep ne zaman gelecek","kapıyı aç lütfen","hey sen de mi geldin","hey ne olur kapıyı aç","akşama ne yemek yapalım","navigasyon sağa dön diyor","hey nerede kaldın telefonu aç","otobanda trafik var mı acaba","hey müziği kim açtı","iki yüz metre sonra sola dönün"]
V=[("A0","tr-TR-AhmetNeural","+0%","+0Hz"),("A1","tr-TR-AhmetNeural","+15%","-25Hz"),("A2","tr-TR-AhmetNeural","-10%","+25Hz"),("E0","tr-TR-EmelNeural","+0%","+0Hz"),("E1","tr-TR-EmelNeural","+15%","+20Hz"),("E2","tr-TR-EmelNeural","-10%","-30Hz")]
os.makedirs("w",exist_ok=True); jobs=[]
for v in V:
    for j,(w,c) in enumerate(itertools.product(("hey novay","hey müzik"),C)): jobs.append((v,f"{v[0]}_p{j}",f"{w}, {c}" if False else f"{w} {c}",C[c],w))
    for j,c in enumerate(N): jobs.append((v,f"{v[0]}_n{j}",c,"yok","konuşma"))
def run(j):
    v,n,t,w,g=j
    for _ in range(4):
        r=subprocess.run(["edge-tts","-v",v[1],"--rate="+v[2],"--pitch="+v[3],"-t",t,"--write-media",f"w/{n}.mp3"],capture_output=True)
        if r.returncode==0 and os.path.getsize(f"w/{n}.mp3")>0: break
    else: return []
    out=[]
    mus="aevalsrc='0.25*sin(2*PI*220*t)*(0.6+0.4*sin(2*PI*2*t))+0.2*sin(2*PI*277*t)+0.2*sin(2*PI*330*t)+0.25*sin(2*PI*110*t)*gt(sin(2*PI*2*t)\\,0.3)+0.12*(random(0)-0.5)*gt(sin(2*PI*4*t)\\,0.7)':s=16000:d=12"
    for k,vol in (("sessiz",0),("muzik",0.12),("yuksekmuzik",0.35)):
        o=f"w/{n}_{k}.wav"
        if vol==0: a=["ffmpeg","-y","-loglevel","error","-i",f"w/{n}.mp3","-af","adelay=1500,apad=pad_dur=1","-ar","16000","-ac","1","-bitexact","-map_metadata","-1",o]
        else: a=["ffmpeg","-y","-loglevel","error","-i",f"w/{n}.mp3","-f","lavfi","-i",mus,"-filter_complex",f"[0]aresample=16000,adelay=1500,apad=pad_dur=1[a];[1]volume={vol}[b];[a][b]amix=inputs=2:duration=first:normalize=0","-ac","1","-bitexact","-map_metadata","-1",o]
        subprocess.run(a,check=True); out.append(f"{o}|{w}|{g} {k}")
    return out
with ThreadPoolExecutor(8) as p: L=[x for r in p.map(run,jobs) for x in r]
open("list.txt","w").write("\n".join(L)); print("TOPLAM dosya",len(L),"beklenen",len(jobs)*3)
