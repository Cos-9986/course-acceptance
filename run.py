"""Local isolated MySQL / Tomcat launcher. No service installation or global configuration."""
import contextlib,os,subprocess as sp,sys,secrets,socket,time,urllib.request,json
from pathlib import Path
os.chdir(Path(__file__).resolve().parent)
# 本批验收已经完成。交付入口不加载真实凭据、不重开本人授权窗口、不重复请求。
for label in ('AI_KEY','AI_ONCE','AI_FREE','AI_MODE','COURSE6134_OWNER','PROJECT6134_READY'):
    os.environ.pop(label,None)
if '--cloud' in sys.argv:raise SystemExit('协作版不接受云端参数。回环测试使用 --probe。')
run=Path('.run')
run.mkdir(exist_ok=True)
if run.is_symlink() or (run/'data').is_symlink():raise RuntimeError('Use a plain project directory')
if '--ui' in sys.argv and ('--test' in sys.argv or '--demo' in sys.argv or '--local' not in sys.argv):raise SystemExit('Use --ui --local with a fresh extraction and the local model')
if '--test' in sys.argv and '--demo' in sys.argv:raise SystemExit('Use --test in a fresh directory without --demo')
os.environ.update(AI_MODE='local' if '--local' in sys.argv and '--test' not in sys.argv else 'off')
if not os.getenv('JAVA_HOME') or not os.getenv('MYSQL_HOME'):
    raise SystemExit('Set JAVA_HOME and MYSQL_HOME per README.md')
java=Path(os.environ['JAVA_HOME'])/'bin'
mysql=Path(os.environ['MYSQL_HOME'])/'bin'
db_port=int(os.environ.get('DB_PORT','36135'))
web_port=int(os.environ.get('WEB_PORT','18635'))
base=f'http://127.0.0.1:{web_port}'
low={'creationflags':sp.BELOW_NORMAL_PRIORITY_CLASS} if os.name=='nt' else {}
def new_pin():
    return str(secrets.randbelow(90000000)+10000000)
author,checker=new_pin(),new_pin()
while author==checker:checker=new_pin()
def free(port):
    with socket.socket() as s:s.bind(('127.0.0.1',port))
def build():
    Path('.run/classes').mkdir(exist_ok=True)
    sp.run([java/'javac','-J-XX:ActiveProcessorCount=2','-encoding','UTF-8','-cp','lib/*','-d','.run/classes',*Path('java').glob('*.java'),'test/Protocol.java'],check=True,**low)
    test={**os.environ,'AI_MODE':'bailian'}
    test.pop('AI_KEY',None);test.pop('AI_FREE',None);test.pop('AI_ONCE',None)
    if '--test' in sys.argv or '--probe' in sys.argv:sp.run([java/'java','-cp',cp,'Protocol'],env=test,check=True,**low)
cp='.run/classes'+os.pathsep+'lib/*'
def state():
    import http.cookiejar
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    def post(action,payload):
        req=urllib.request.Request(base+'/'+action,data=json.dumps(payload).encode(),headers={'Origin':base,'Content-Type':'application/json'})
        with op.open(req,timeout=5) as r:return json.load(r)
    post('login',{'pin':author})
    try:
        with op.open(base+'/state',timeout=6) as r:return json.load(r)
    finally:post('logout',{})
@contextlib.contextmanager
def server():
    free(db_port);free(web_port)
    root=secrets.token_hex(24);pw=secrets.token_hex(24)
    clean={k:v for k,v in os.environ.items() if k not in ['AI_KEY','MYSQL_PWD','MYSQL_TCP_PORT','DB_PASS']}
    # 仅 MySQL 子进程使用本地临时路径，避免继承不兼容的长临时目录。
    clean.update(TMP='.',TEMP='.',TMPDIR='.')
    args=['mysqld.exe','--no-defaults','--basedir='+os.path.relpath(mysql.parent).replace(chr(92),'/'),'--datadir=./.run/data','--console','--mysqlx=OFF','--skip-log-bin','--innodb-buffer-pool-size=32M','--performance-schema=OFF','--max-connections=20','--secure-file-priv=NULL','--bind-address=127.0.0.1',f'--port={db_port}']
    # V3 的所有权标记独立，拒绝加载其他版本的数据目录。
    marker=run/'owned-6134-v3'
    if not (run/'data').exists():
        if marker.exists():raise RuntimeError('Missing private data directory')
        with open(run/'initialize.log','wb') as log:
            sp.run([*args,'--initialize-insecure'],stdout=log,stderr=log,executable=mysql/'mysqld.exe',env=clean,check=True,**low)
        marker.write_text('6134',encoding='ascii')
    if not marker.is_file() or marker.read_text(encoding='ascii')!='6134':raise RuntimeError('Unknown database; stopping')
    seed=run/('init-'+secrets.token_hex(8)+'.sql')
    seed.write_text(f"""ALTER USER 'root'@'localhost' IDENTIFIED BY '{root}';
CREATE DATABASE IF NOT EXISTS course6134 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs;
CREATE USER IF NOT EXISTS 'course6134'@'127.0.0.1' IDENTIFIED BY '{pw}';
ALTER USER 'course6134'@'127.0.0.1' IDENTIFIED BY '{pw}';
GRANT SELECT,INSERT,UPDATE,DELETE,CREATE,REFERENCES ON course6134.* TO 'course6134'@'127.0.0.1';
""",encoding='ascii')
    db=app=None
    try:
        with open(run/'mysql.log','ab') as log:
            db=sp.Popen([*args,'--init-file=../'+seed.name],executable=mysql/'mysqld.exe',env=clean,stdout=log,stderr=log,**low)
        for i in range(200):
            if db.poll()!=None:raise RuntimeError('MySQL failed, see .run/mysql.log')
            try:
                with socket.create_connection(('127.0.0.1',db_port),timeout=2) as sock:
                    if sock.recv(8):break
            except OSError:time.sleep(.25)
        else:raise TimeoutError('MySQL')
        seed.unlink()
        env={**os.environ,'AUTHOR_PIN':author,'CHECKER_PIN':checker,'DEMO':'1' if '--demo' in sys.argv else '0','DB_PASS':pw,'WEB_PORT':str(web_port),'DB_PORT':str(db_port)}
        app=sp.Popen([java/'java','-XX:ActiveProcessorCount=2','-Xmx192m','--add-opens=java.base/java.lang=ALL-UNNAMED','--add-opens=java.rmi/sun.rmi.transport=ALL-UNNAMED','-Dfile.encoding=UTF-8','-Dsun.stdout.encoding=UTF-8','-Dsun.stderr.encoding=UTF-8','-Djava.net.useSystemProxies=false','-cp',cp,'Main'],stdin=sp.PIPE,env=env,**low)
        for i in range(120):
            if app.poll()!=None:raise RuntimeError('Tomcat failed')
            try:state();break
            except OSError:time.sleep(.25)
        else:raise TimeoutError('Tomcat')
        print('Local 6134:',base,flush=True)
        yield
    finally:
        seed.unlink(missing_ok=True)
        if app and app.poll() is None:
            try:app.communicate(input=b'\n',timeout=15)
            except sp.TimeoutExpired:app.terminate();app.wait()
        if db and db.poll() is None:
            try:
                sp.run(['mysqladmin.exe','--no-defaults','--protocol=tcp','-h127.0.0.1','-P'+str(db_port),'-uroot','shutdown'],executable=mysql/'mysqladmin.exe',env={**clean,'MYSQL_PWD':root},timeout=30,**low)
                db.wait(15)
            finally:
                if db.poll() is None:db.terminate();db.wait()
if __name__=='__main__':
    build()
    if '--probe' in sys.argv:
        print('PASS AI adapter local inspection only')
    elif '--test' in sys.argv:
        if (run/'data').exists():raise SystemExit('Self-test requires fresh extraction')
        with server():
            if state()['tasks']:raise RuntimeError('Tests require a fresh extraction')
            sp.run(['node','test/api.mjs'],env={**os.environ,'WEB_PORT':str(web_port),'AUTHOR_PIN':author,'CHECKER_PIN':checker},check=True,**low)
            before=state()
        with server():
            assert state()==before
            print('PASS MySQL + Tomcat restart, all 7 tables identical',len(before['history']))
    elif '--ui' in sys.argv:
        if (run/'data').exists():raise SystemExit('UI tests require fresh extraction')
        with server():
            sp.run(['node','test/browser.mjs'],env={**os.environ,'WEB_PORT':str(web_port),'AUTHOR_PIN':author,'CHECKER_PIN':checker},check=True,**low)
            before=state()
        with server():
            assert state()==before
            print('PASS UI restart',len(before['history']))
    else:
        with server():
            print('Temporary role codes (local demonstration only)')
            print('A / 登记员',author,'   B / 复核员',checker)
            try:input('Press Enter to stop this instance.\n')
            except EOFError:pass



