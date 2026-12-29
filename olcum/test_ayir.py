# ozellik.py ile aynı ayırma
import glob,random,os,pickle
random.seed(3)
mus=sorted(glob.glob("cache/musan/music/**/*.wav",recursive=True)); noi=sorted(glob.glob("cache/musan/noise/**/*.wav",recursive=True)); spe=sorted(glob.glob("cache/musan/speech/**/*.wav",recursive=True)); tr=sorted(glob.glob("cache/TR/**/*.flac",recursive=True)+glob.glob("cache/TR/**/*.wav",recursive=True))
for l in (mus,noi,spe,tr): random.shuffle(l)
print("DOSYA müzik",len(mus),"gürültü",len(noi),"konuşma",len(spe),"türkçe",len(tr),flush=True)
test=dict(mus=mus[:len(mus)//8],tr=tr[:len(tr)//2]); mus=mus[len(mus)//8:]; tr=tr[len(tr)//2:]
import shutil; os.makedirs("cache/test",exist_ok=True)
for k in test: test[k]=[shutil.copy(f,f"cache/test/{k}_{i}_{os.path.basename(f)}") for i,f in enumerate(test[k])]
pickle.dump(test,open("cache/test.pkl","wb"))
