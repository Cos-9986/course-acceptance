"""Windows launch and isolated self-test, with no global installation."""
import os, sys, shutil, tempfile, subprocess as sp
from pathlib import Path

home=Path(__file__).resolve().parent
os.chdir(home)
env=dict(os.environ)
env.pop("AI_KEY",None)
env["PYTHONUTF8"]="1"
for name,exe in (("JAVA_HOME","javac.exe"),("MYSQL_HOME","mysqld.exe")):
    location=Path(env.get(name,"."))
    if not (location/"bin"/exe).is_file():
        location=Path(input(f"Path to {name} (folder containing bin): ").strip().strip('"'))
    if not (location/"bin"/exe).is_file():raise SystemExit("Missing "+exe)
    env[name]=str(location.resolve())

def run(folder,args):
    sp.run([sys.executable,"-B","run.py",*args],cwd=folder,env=env,check=True)

if "--check" in sys.argv:
    if not shutil.which('node'):raise SystemExit("Requires Node.js 24")
    # 独立空库，不执行用户工作区内的 SQL，不清除已有数据。
    env["DB_PORT"]="36136"
    env["WEB_PORT"]="18636"
    with tempfile.TemporaryDirectory(prefix="verify6134-",dir=home) as folder:
        path=Path(folder)
        for f in ("run.py","schema.sql","seed.sql"):shutil.copy2(home/f,path/f)
        for f in ("lib","web","test","java"):shutil.copytree(home/f,path/f)
        run(path,["--test"])
    print("PASS isolated self-test, private instance stopped")
else:
    run(home,["--demo"] if "--demo" in sys.argv else [])
