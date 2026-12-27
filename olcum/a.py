import json,subprocess,asyncio,os,wave,random,sys,array
from vosk import Model,KaldiRecognizer,SetLogLevel
SetLogLevel(-1)
m=Model("model")
for w in "hey novay nova novak navay no vay ne hay ey hayır sonraki önceki dur devam sesi aç kıs beğendim çal tarkan sezen aksu müslüm gürses favorileri karadeniz radyo durdur geç atla asistan müzik kanka dinle".split():
    print("KELIME",w,m.vosk_model_find_word(w.encode() if isinstance(w,str) else w) if hasattr(m,'vosk_model_find_word') else None)
P=["hey novay","hey novay tarkan çal","hey novay sonraki şarkı","hey novay dur","hey novay sesi aç","hey novay bunu beğendim","hey novay sezen aksu çal","hey novay karadeniz türküleri çal","hey novay kral fm aç","hey novay müslüm gürses affet çal","hey novay taylor swift çal","hey novay önceki şarkı","hey novay devam et","hey novay ne çalıyor"]
N=["bugün hava çok güzel haydi dışarı çıkalım","hey ne var ne yok","hayır ona söyleme yarın gelecek","evet nova diye bir araba vardı","hey oğlum buraya gel","ne olay ama","her akşam aynı şey oluyor","kasım ayı novembır demek","ankara yolunda trafik çok yoğun","bir sonraki şarkıyı bekliyorum","hey ahmet nasılsın","ay ne güzel bir şarkı bu"]
def tts(t,v,o):
    k,n=v
    if k=="edge": subprocess.run(["edge-tts","-v",n,"-t",t,"--write-media","x.mp3"],check=True,capture_output=True); s="x.mp3"
    elif k=="gtts": subprocess.run(["gtts-cli","-l","tr",t,"-o","x.mp3"],check=True,capture_output=True); s="x.mp3"
    elif k=="espeak": subprocess.run(["espeak-ng","-v",n,"-s","150","-w","x.wav",t],check=True); s="x.wav"
    else: subprocess.run(["piper","-m",n+".onnx","-f","x2.wav"],input=t.encode(),check=True,capture_output=True); s="x2.wav"
    subprocess.run(["ffmpeg","-y","-loglevel","error","-i",s,"-af","adelay=500,apad=pad_dur=0.8","-ar","16000","-ac","1",o],check=True)
V=[("edge","tr-TR-AhmetNeural"),("edge","tr-TR-EmelNeural"),("gtts","g"),("piper","tr_TR-dfki-medium"),("piper","tr_TR-fahrettin-medium"),("piper","tr_TR-fettah-medium"),("espeak","tr")]
def rec(o,g=None,noise=0):
    r=KaldiRecognizer(m,16000,g) if g else KaldiRecognizer(m,16000)
    d=array.array('h',wave.open(o).readframes(10**9))
    if noise: d=array.array('h',[max(-32768,min(32767,int(x+random.gauss(0,noise)))) for x in d])
    out=[];b=d.tobytes()
    for i in range(0,len(b),6400):
        if r.AcceptWaveform(b[i:i+6400]): out.append(json.loads(r.Result())["text"])
    out.append(json.loads(r.FinalResult())["text"]); return " ".join(x for x in out if x)
os.makedirs("w",exist_ok=True)
for i,v in enumerate(V):
    for j,t in enumerate(P+N):
        o=f"w/{i}_{j}.wav"
        try: tts(t,v,o)
        except Exception as e: print("TTSHATA",v,str(e)[:80]); break
        print("DUYDU",v[1][:14],"|",t,"|",rec(o),"| G:",rec(o,noise=600))
