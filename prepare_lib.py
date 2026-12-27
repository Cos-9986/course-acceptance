"""只读取本机已有的四个运行依赖。先全量核对，通过后仅补充不存在的 JAR 文件。"""
from pathlib import Path
import sys, hashlib
FILES={
    "gson-2.12.1.jar": "ebee13d5fb7477cd7f1cc010e0c356df8ca80709715248da97f79e35ccb4fbec",
    "mysql-connector-j-9.2.0.jar": "7e9941bbdcca244d878ea95bfff788fd9ba6a65af757f24be6c632930d61c7ed",
    "tomcat-annotations-api-10.1.61.jar": "8d408d675d89da99f86171ead3067f9e947accf722e3785e6775e9af387ff3a6",
    "tomcat-embed-core-10.1.61.jar": "57b8e4bdb3a49163c3a6a501929240531523c111ff53844c9f82efba60f789f7"
}
dst=Path(__file__).resolve().parent/'lib'
src=Path(sys.argv[1].strip('"')) if len(sys.argv)>1 else dst
if dst.is_symlink():raise SystemExit('Use a normal lib directory')
verified={}
for n,h in FILES.items():
    p=(dst/n) if (dst/n).exists() else (src/n)
    if not p.is_file() or p.is_symlink():raise SystemExit('Missing dependency: '+n)
    b=p.read_bytes()
    if hashlib.sha256(b).hexdigest()!=h:raise SystemExit('Wrong version or checksum: '+n)
    verified[n]=b
dst.mkdir(exist_ok=True)
for n,b in verified.items():
    if not (dst/n).exists():
        with (dst/n).open('xb') as f:f.write(b)
print("PASS 4 dependencies (local only)")
