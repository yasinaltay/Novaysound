# Yapay seslerle örnek üretimi: 6 dilin çok konuşmacılı Piper sesleri, Türkçe okunuşla
import numpy as np, random, sys, pickle
from multiprocessing import Pool
TR="tr_TR-dfki-medium"
VO={"tr_TR-dfki-medium":18,"de_DE-mls-medium":34,"fr_FR-mls-medium":22,"nl_NL-mls-medium":14,"en_US-libritts_r-medium":12}
POS={"m":["hey müzik","hey müzik!","hey, müzik","hey müzik?"],"n":["hey novay","hey novay!","hey, novay","hey novay?"]}
CMD="tarkan çal|sezen aksu gülümse çal|sonraki şarkı|önceki şarkı|dur|durdur|devam et|sesi aç|sesi kıs|bunu beğendim|radyo aç|ne çalıyor|müslüm gürses çal|kapat|bir şarkı çal".split("|")
NEG="""hey|müzik|novay|hey ahmet|hey mehmet|hey merhaba|hey canım|hey dostum|hey oğlum|hey sen|hey dur|hey bak|hey ne var|hey ne var ne yok|hey ne oldu|hey ne yapıyorsun|hey nerede kaldın|hey normal|hey nokta|hey numara|hey nora|hey nuray|hey olay|hey onay|hey no|hey nova|hey novak|hey dolay|hey kolay|hey kovay|hey müdür|hey müşteri|hey mücahit|hey müziği kim açtı|hey müzikler güzelmiş|hey müze|hey mühim|hey minik|hey mizah|hey melek|hey fizik|bu müzik|güzel müzik|pop müzik|müzik aç|müziği aç|müzik çal|müziğin sesi çok açık|her müzik|hem müzik|en müzik|ev müzik|şey müzik|bey müzik|ney müziği|halk müziği|türk müziği|rock müzik|ve müzik|ne müzik ama|hayır|hayır olmaz|haydi gidelim|haydi|heyecan|heykel|hepsi|her gün|her olay|her ay|ne olay|bu olay|o olay|kolay|dolayı|on ay|bir ay|no way|novada|hey google|hey siri|okey|peki|tamam|evet|bugün hava çok güzel|yarın görüşürüz|nasılsın|teşekkür ederim|günaydın|iyi akşamlar|ne zaman geleceksin|kapıyı kapat|sağa dönün|iki yüz metre sonra sola dönün|hız sınırı|telefon çalıyor|annem aradı|yemek hazır|şarkıyı değiştir|sesi aç|sonraki şarkı|devam et|tarkan çal|seni seviyorum|gel buraya|git başımdan|meyve suyu|beyin|zeyno|zeynep|neyi|seyahat|deniz|eylül|heves|hiç|müsait misin|müslüm gürses|mümkün değil""".split("|")
def job(a):
    seed,voice,items=a
    from piper import PiperVoice; from piper.config import SynthesisConfig
    import onnxruntime as o; I=o.InferenceSession
    if not hasattr(o,'_tek'):
        o._tek=1
        def one(m,sess_options=None,**k):
            q=o.SessionOptions(); q.intra_op_num_threads=1; q.inter_op_num_threads=1; return I(m,sess_options=q,**k)
        o.InferenceSession=one
    import logging; logging.disable(logging.CRITICAL)
    random.seed(seed); np.random.seed(seed)
    tr=PiperVoice.load(f"cache/{TR}.onnx"); v=PiperVoice.load(f"cache/{voice}.onnx"); n=v.config.num_speakers
    from scipy.signal import resample_poly
    out=[]; memo={}
    for lab,t in items:
        if t not in memo: memo[t]=[p for s in tr.phonemize(t) for p in s]
        ids=v.phonemes_to_ids(memo[t])
        c=SynthesisConfig(speaker_id=random.randrange(n) if n>1 else None,length_scale=random.uniform(.75,1.35),noise_scale=random.uniform(.4,.9),noise_w_scale=random.uniform(.5,1.))
        x=v.phoneme_ids_to_audio(ids,c); x=(x[0] if isinstance(x,tuple) else x).astype(np.float32)
        r=v.config.sample_rate
        if r!=16000: from math import gcd; g=gcd(r,16000); x=resample_poly(x,16000//g,r//g)
        p=np.abs(x).max()
        if p<1e-3: continue
        x=x/p; k=np.convolve(np.abs(x),np.ones(320)/320,"same"); w=np.where(k>.02)[0]
        if len(w)<1600: continue
        x=x[w[0]:w[-1]+1]
        if lab in "mn" and len(x)>1.75*16000: continue
        out.append((lab,(x*30000).astype(np.int16)))
    return out
if __name__=="__main__":
    random.seed(0); A=[]; seed=0
    vs=list(VO); ws=list(VO.values())
    def add(lab,texts,total):
        global seed
        for v,w in VO.items():
            n=int(total*w/100)
            for i in range(0,n,250): seed+=1; A.append((seed,v,[(lab,random.choice(texts)) for _ in range(min(250,n-i))]))
    add("m",POS["m"],9000); add("n",POS["n"],9000); add("c",CMD,3000); add("x",NEG,16000)
    K=int(sys.argv[1]); A=A[K::4]; print('IS',len(A),flush=True); import time; t0=time.time(); R=[]
    with Pool(4) as p:
        for k,r in enumerate(p.imap_unordered(job,A)):
            R+=r
            if k%5==0: print('ILERLEME',k,len(R),round(time.time()-t0),flush=True)
    from collections import Counter; print("URETILDI",Counter(a for a,_ in R),flush=True); pickle.dump(R,open(f"tts/{K}.pkl","wb"))
