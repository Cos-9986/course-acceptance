import assert from 'node:assert/strict'
const base='http://127.0.0.1:'+process.env.WEB_PORT
const cookies={}
let n=0
async function request(who,path,data,origin=base){
 const headers={origin,'Content-Type':'application/json'}
 if(cookies[who])headers.Cookie=cookies[who]
 return fetch(base+'/'+path,{method:data===undefined?'GET':'POST',headers,body:JSON.stringify(data)})
}
async function check(who,path,data,expected=200,origin){
 const r=await request(who,path,data,origin),v=await r.json()
 console.log('case',++n,who,path,r.status,r.ok?'OK':v)
 assert.equal(r.status,expected)
 if(path==='login'&&r.ok){
   const cookie=r.headers.get('set-cookie')
   assert.match(cookie,/HttpOnly/i);assert.match(cookie,/SameSite=Strict/i)
   cookies[who]=cookie.split(';')[0]
 }
 return v
}
const state=()=>request('a','state').then(r=>r.json())
const A={title:'检索',owner:'示例甲'}
await check('guest','state',undefined,401)
await check('guest','add',A,401)
await check('guest','login',{pin:'invalid'},401)
await check('a','login',{pin:process.env.AUTHOR_PIN})
await check('b','login',{pin:process.env.CHECKER_PIN})
assert.equal((await check('b','state')).role,'复核员')
await check('a','add',A,403,'https://example.invalid')
await check('a','add',{...A,title:' '.repeat(4100)},413)
await check('a','add',{...A,title:' '},400)
await check('b','add',{...A,role:'登记员'},403)
await check('a','add',A)
await check('a','add',A,409)
await check('a','add',{...A,owner:'示例乙'})
await check('a','finish',{id:99,revision:0,evidence:'A'},404)
const second=(await state()).tasks[0].id
const id=1,note='已核对'
async function withRev(extra={},task=id){
 const revision=(await state()).tasks.find(t=>t.id===task).revision
 return {id:task,revision,note,...extra}
}
async function op(path,data={},code=200,role='a',task=id){
 const before=await state()
 await check(role,path,await withRev(data,task),code)
 if(code!==200)assert.deepEqual(await state(),before)
}
const approve=status=>op('assess',{status},200,'b')
const submit=()=>op('assess',{status:'待审'})
const proof={evidence:'检索测试通过 · T1'}
await op('finish',{},400)
await op('finish',proof,409)
await op('review',{},503)
await op('unknown',{},404)
await op('plan',{priority:'普通',due:'2027-02-29'},400)
await op('plan',{priority:'普通',due:'2027-01-01'})
await op('plan',{priority:'紧急',due:'2027-01-02'})
assert.equal((await state()).plan[0].priority,'紧急')
await op('unplan')
await op('check')
await op('assess',{status:'待审'},409)
const flag={item:1,ok:1}
await op('toggle',flag,403)
await op('toggle',flag,409,'b',second)
await op('toggle',flag,200,'b')
await op('toggle',{...flag,ok:0},200,'b')
await op('drop',{item:1})
await op('check')
await op('case',{steps:'输入空值',expected:'提示输入关键词'})
await op('assess',{status:'待审'},409)
await op('toggle',{item:2,ok:1},200,'b')
await op('run',{item:1,result:'通过'},403,'b')
await op('run',{item:1,result:'失败',note:'无提示'})
await op('assess',{status:'待审'},409)
await op('issue',{problem:'缺少提示'})
await op('finish',proof,409)
const fix={issue:1,resolution:'复测时弹出提示'}
await op('resolve',fix,403)
await op('resolve',fix,409,'b',second)
await op('resolve',fix,200,'b')
await op('resolve',fix,409,'b')
await op('run',{item:1,result:'通过',note:'已提示'})
await op('finish',proof,409)
await submit()
await op('assess',{status:'通过',role:'复核员'},403)
const stale=await withRev({status:'通过'})
await op('assess',{status:'撤回'})
await submit()
await check('b','assess',stale,409)
assert.equal((await state()).decision[0].status,'待审')
await approve('退回')
await submit()
await approve('通过')
await op('run',{item:99,result:'通过'},409)
assert.equal((await state()).decision[0].status,'通过')
await op('plan',{priority:'紧急',due:'2027-01-15'})
assert.equal((await state()).decision[0].status,'待修订')
await op('finish',proof,409)
await submit()
await approve('通过')
await op('finish',proof,403,'b')
const final=await withRev(proof)
const codes=(await Promise.all([request('a','finish',final),request('a','finish',final)])).map(r=>r.status).sort()
assert.deepEqual(codes,[200,409]);console.log('concurrent finish',codes)
await op('issue',{problem:'已冻结'},409)
await op('reopen',{reason:'调整规则'})
const s=await state()
assert.equal(s.tasks.at(-1).evidence,'')
assert.equal(s.scenario[0].result,'待测')
assert.equal(s.criterion[0].ok,0)
assert.equal(s.decision[0].status,'待修订')
assert.equal(s.history.filter(e=>e.note===proof.evidence).length,1)
assert.equal(s.history.find(e=>e.action==='评审 · 通过').actor,'复核员')
await check('b','logout',{})
await check('b','state',undefined,401)
await check('b','issue',final,401)
console.log('PASS cases',n,'+ concurrent pair; history',s.history.length,'permission, workflow, rollback, stale decision, restart snapshot ready')

