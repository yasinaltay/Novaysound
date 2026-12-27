import json,subprocess,asyncio,os,wave,random,sys,array
from vosk import Model,KaldiRecognizer,SetLogLevel
SetLogLevel(-1)
m=Model("model")
for w in "hey novay nova novak navay no vay ne hay ey hayır sonraki önceki dur devam sesi aç kıs beğendim çal tarkan sezen aksu müslüm gürses favorileri karadeniz radyo durdur geç atla asistan müzik kanka dinle".split():
    print("KELIME",w,m.vosk_model_find_word(w) if hasattr(m,'vosk_model_find_word') else None)

C=["","tarkan çal","sonraki şarkı","dur","sesi aç","bunu beğendim","sezen aksu çal","önceki şarkı","devam et","sesi kıs","müslüm gürses affet çal"]
P=[w+" "+c for w in ("hey novay","hey müzik") for c in C]
N=["bugün hava çok güzel haydi dışarı çıkalım","hey ne var ne yok","hayır ona söyleme yarın gelecek","hey oğlum buraya gel","ne olay ama","her akşam aynı şey oluyor","bir sonraki şarkıyı bekliyorum","hey ahmet nasılsın","ay ne güzel bir şarkı bu","hey dur bakalım nereye gidiyorsun","hey ne yapıyorsun sen","müziğin sesi çok açık","normal bir gün geçirdim","numarayı aldın mı","zeynep ne zaman gelecek","kapıyı aç lütfen","telefon çalıyor bak","hey sen de mi geldin"]
V=[("edge","tr-TR-AhmetNeural","+0%"),("edge","tr-TR-AhmetNeural","+20%"),("edge","tr-TR-EmelNeural","+0%"),("edge","tr-TR-EmelNeural","+20%"),("edge","de-DE-FlorianMultilingualNeural","+0%"),("edge","de-DE-SeraphinaMultilingualNeural","+0%"),("edge","fr-FR-RemyMultilingualNeural","+0%"),("edge","en-US-AndrewMultilingualNeural","+0%"),("gtts","g",""),("piper","tr_TR-dfki-medium","")]
def tts(t,v,o):
    k,n,r=v
    if k=="edge": subprocess.run(["edge-tts","-v",n,"--rate="+r,"-t",t,"--write-media","x.mp3"],check=True,capture_output=True); s="x.mp3"
    elif k=="gtts": subprocess.run(["gtts-cli","-l","tr",t,"-o","x.mp3"],check=True,capture_output=True); s="x.mp3"
    else: subprocess.run(["piper","-m",n+".onnx","-f","x2.wav"],input=t.encode(),check=True,capture_output=True); s="x2.wav"
    subprocess.run(["ffmpeg","-y","-loglevel","error","-i",s,"-af","adelay=500,apad=pad_dur=0.8","-ar","16000","-ac","1",o],check=True)
G=json.dumps(["hey no vay","hey no bay","hey no may","hey no ay","hey nur ay","hey müzik","hey","[unk]"],ensure_ascii=False)
import time
T={}
def rec(o,g=None,noise=0):
    r=KaldiRecognizer(m,16000,g) if g else KaldiRecognizer(m,16000)
    d=array.array('h',wave.open(o).readframes(10**9))
    if noise: d=array.array('h',[max(-32768,min(32767,int(x+random.gauss(0,noise)))) for x in d])
    out=[];b=d.tobytes();t0=time.time()
    for i in range(0,len(b),6400):
        if r.AcceptWaveform(b[i:i+6400]): out.append(json.loads(r.Result())["text"])
    out.append(json.loads(r.FinalResult())["text"]);a=T.setdefault(bool(g),[0,0]);a[0]+=time.time()-t0;a[1]+=len(d)/16000
    return " ".join(x for x in out if x)
random.seed(1)
for i,v in enumerate(V):
    for t in P+N:
        t=t.strip()
        try: tts(t,v,"o.wav")
        except Exception as e: print("TTSHATA",v,str(e)[:80]); continue
        print("DUYDU",i,"|",t,"|",rec("o.wav"),"|",rec("o.wav",noise=250),"|",rec("o.wav",G),"|",rec("o.wav",G,250))
print("SURE",T)
