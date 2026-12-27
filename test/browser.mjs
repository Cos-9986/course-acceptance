import {chromium} from 'playwright-core'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import {mobileMatrix} from './mobile.mjs'
const base='http://127.0.0.1:'+process.env.WEB_PORT
const folder='.run/shots',film='.run/capture',record=process.env.V3_CAPTURE==='yes'
fs.mkdirSync(folder,{recursive:true})
if(record)fs.mkdirSync(film,{recursive:true})
let browser,ctx,p,cdp,isPhone=false,part=0,frame=0
const errors=[],timeline=[]
const pause=n=>p.waitForTimeout(record?n:25)
const el=s=>p.locator(s).first()
const btn=name=>p.getByRole('button',{name,exact:true}).first()
const field=x=>el('input[name="'+x+'"]')
const snap=k=>p.screenshot({path:folder+'/'+k+'.png'})
const state=()=>p.request.get(base+'/state').then(r=>r.json())
function capture(buffer){
 if(!part||!record)return
 const name=String(++frame).padStart(6,'0')+'.jpg'
 fs.writeFileSync(film+'/'+name,buffer)
 timeline.push({part,name,time:Date.now()})
}
async function stop(){
 if(cdp){await cdp.send('Page.stopScreencast');await cdp.detach();cdp=null}
 if(ctx){await ctx.close();ctx=null}
}
async function page(phone=false){
 await stop()
 isPhone=phone
 ctx=await browser.newContext({viewport:phone?{width:390,height:844}:{width:1180,height:794},isMobile:phone,hasTouch:phone,deviceScaleFactor:1,locale:'zh-CN'})
 p=await ctx.newPage()
 p.setDefaultTimeout(5000)
 p.on('pageerror',e=>errors.push(e.message))
 await p.goto(base)
 await el('.login input').waitFor()
 if(record){
   // 仅用于录制的指针光环，覆盖在本次无头页面，不改业务数据。
   await p.evaluate(()=>{
    const marker=document.createElement('div')
    marker.style.cssText='position:fixed;z-index:9999;pointer-events:none;transform:translate(-50%,-50%);border-radius:50%;width:25px;height:25px;border:3px solid #d0690e;background:#ffbb4738;display:none'
    document.body.append(marker)
    let t
    for(const evt of ['pointermove','pointerdown'])document.addEventListener(evt,e=>{
      clearTimeout(t)
      Object.assign(marker.style,{left:e.clientX+'px',top:e.clientY+'px',display:'block',background:evt==='pointerdown'?'#feaa3a99':'#ffbb4738'})
      t=setTimeout(()=>marker.style.display='none',310)
    })
   })
   cdp=await ctx.newCDPSession(p)
   cdp.on('Page.screencastFrame',({data,sessionId})=>{
     cdp?.send('Page.screencastFrameAck',{sessionId}).catch(()=>{})
     capture(Buffer.from(data,'base64'))
   })
   await cdp.send('Page.startScreencast',{format:'jpeg',quality:94,everyNthFrame:1})
 }
}
async function point(l){
 await l.scrollIntoViewIfNeeded()
 const b=await l.boundingBox()
 if(record&&!isPhone&&b)await p.mouse.move(b.x+b.width/2,b.y+b.height/2,{steps:13})
}
async function click(l){
 await point(l)
 if(isPhone)await l.tap()
 else await l.click()
 await pause(380)
}
async function type(l,v){
 await click(l)
 await l.fill('')
 if(record&&!isPhone)await l.pressSequentially(v,{delay:70})
 else await l.fill(v)
 await pause(230)
}
async function tab(k){await click(el('[data-tab="'+k+'"]'));await el('nav .active[data-tab="'+k+'"]').waitFor()}
async function enter(author=true){
 await el('.login input').fill(author?process.env.AUTHOR_PIN:process.env.CHECKER_PIN)
 await click(btn('进入工作台'));await el('.badge').waitFor()
 assert.equal(await el('.badge').innerText(),author?'登记员':'复核员')
}
async function leave(){await click(btn('退出'));await el('.login').waitFor()}
async function save(label,msg=label+'成功'){
 await click(btn(label))
 await p.waitForFunction(s=>document.querySelector('#msg')?.innerText.includes(s),msg)
 await el('#msg').scrollIntoViewIfNeeded()
}
async function one(label,value,msg){
 const f=btn(label).locator('..').locator('input').first()
 await type(f,value);await save(label,msg)
}
const keyword=()=>p.getByPlaceholder('输入关键词筛选')
async function cue(n,act,key){
 assert.equal(n,part+1)
 part=n
 if(record)capture(await p.screenshot({type:'jpeg',quality:95}))
 console.log('cue',n)
 await act()
 await pause(420)
 if(record)capture(await p.screenshot({type:'jpeg',quality:95}))
 if(key)await snap(key)
 assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth))
}
async function download(){
 const promise=p.waitForEvent('download')
 await click(btn('导出 JSON 快照'))
 const file=await promise
 const data=JSON.parse(fs.readFileSync(await file.path(),'utf8'))
 const {ai,role,...snapshot}=await state()
 assert.deepEqual(data,snapshot)
 console.log('PASS download',data.tasks.length,data.issues.length,data.history.length)
 fs.writeFileSync(folder+'/export-'+part+'.json',JSON.stringify(data,null,2))
}
async function run(){
 browser=await chromium.launch({channel:'chrome',chromiumSandbox:true,headless:true})
 await page()
 console.log('Chrome',browser.version(),'Vue',await p.evaluate(()=>Vue.version))
 await cue(1,async()=>{await point(el('.login input'));await click(el('.login input'))},'welcome')
 await cue(2,()=>enter())
 await cue(3,async()=>{await tab('summary');await tab('work')},'empty')
 const title='按关键词检索图书'
 await cue(4,()=>type(field('title'),title))
 await cue(5,async()=>{await type(field('owner'),'示例甲');await save('登记任务')},'added')
 await cue(6,async()=>{await type(field('title'),title);await type(field('owner'),'示例甲');await save('登记任务','同名')},'3c')
 assert.equal((await state()).tasks.length,1)
 await cue(7,async()=>{await type(keyword(),'图书');await el('[aria-label="筛选类型"]').selectOption('待验收')})
 await cue(8,async()=>{await tab('plan');await field('due').fill('2027-01-08');await save('设定计划')})
 await cue(9,async()=>{await field('due').fill('2026-12-01');await el('[name="priority"]').selectOption('紧急');await save('修改计划');await el('[aria-label="计划排序"]').selectOption('只看逾期')},'5d')
 await cue(10,async()=>{await tab('criterion');await one('添加条件','仅输入空格时提示请输入关键词')},'criterion')
 await cue(11,async()=>{await tab('scenario');await type(field('steps'),'输入三个空格后点击查询')})
 await cue(12,async()=>{await type(field('expected'),'显示请输入关键词，不列出全部图书');await save('新增用例')},'case')
 await cue(13,()=>one('记录结果','返回了全部图书，未显示提示'),'fail')
 await cue(14,async()=>{await el('[aria-label="执行结果"]').selectOption('失败');await tab('log');await type(keyword(),'失败')})
 await cue(15,async()=>{await tab('work');await one('登记缺陷','空格输入触发全量查询')},'bug')
 await cue(16,()=>one('登记成果','普通关键词可查询','复测并关闭'),'10xc')
 await cue(17,async()=>{await tab('bugs');await el('[aria-label="筛选类型"]').selectOption('待复测');await type(keyword(),'空格')},'pending')
 assert.equal(await btn('关闭缺陷').count(),0)
 await cue(18,async()=>{await leave();await enter(false)},'checker')
 await cue(19,async()=>{await tab('bugs');await type(field('resolution'),'去除前后空白后复测，已显示输入提示')})
 await cue(20,async()=>{await save('关闭缺陷');await el('[aria-label="筛选类型"]').selectOption('已关闭')},'resolved')
 await cue(21,async()=>{await tab('criterion');await one('确认核对','复核空白输入提示，结果符合条件')},'12c')
 await cue(22,async()=>{await tab('scenario');await point(el('.panel'));assert.equal(await btn('记录结果').count(),0)},'readonly')
 await cue(23,async()=>{await leave();await enter();await tab('decision')})
 await cue(24,()=>one('送审','已完成复测','全部用例通过'),'blocked')
 await cue(25,async()=>{await tab('scenario');await type(field('note'),'提示请输入关键词，未返回图书')})
 await cue(26,async()=>{await el('select[name="result"]').selectOption('通过');await save('记录结果')},'13c')
 await cue(27,async()=>{await tab('log');await type(keyword(),'用例 #1')},'repeat')
 await cue(28,async()=>{await tab('decision');await one('送审','空输入已复测，清单已核对')},'sent')
 await cue(29,async()=>{await one('撤回','补充用例依据');await one('送审','详见用例一和缺陷一的复测结果')})
 await cue(30,async()=>{await leave();await enter(false);await tab('decision');assert.equal(await btn('撤回').count(),0)})
 await cue(31,()=>one('退回','请补充普通关键词命中的观察'),'14xc')
 await cue(32,async()=>{await leave();await enter();await tab('decision')})
 await cue(33,()=>one('送审','输入数据库，命中两条含该词的示例书目'),'15c')
 await cue(34,async()=>{await leave();await enter(false);await tab('decision')})
 await cue(35,()=>one('通过','核对正常查询及空格边界，均符合预期'),'approved')
 await cue(36,async()=>{await tab('log');await type(keyword(),'评审')},'reviewlog')
 await cue(37,async()=>{await leave();await enter();await type(field('evidence'),'记录 B · 空格与普通关键词已复核')})
 await cue(38,async()=>{await save('登记成果');assert.equal(await btn('登记缺陷').count(),0)},'finished')
 await cue(39,async()=>{await tab('summary');await download()},'export1')
 await cue(40,async()=>{await tab('work');await one('重新打开','新增超长关键词边界检查')},'reopen')
 await cue(41,async()=>{await tab('criterion');await tab('scenario');await tab('decision')},'reset')
 await cue(42,async()=>{await tab('log');await type(keyword(),'记录 B');assert.equal(await p.locator('article').count(),1)},'18b')
 const before=await state()
 await cue(43,async()=>{await tab('work');await click(el('summary'));await el('details').scrollIntoViewIfNeeded()},'ai-mode')
 await cue(44,async()=>{await click(btn('生成验收建议'));await p.waitForFunction(()=>document.querySelector('.answer')?.innerText.includes('本机 Qwen建议'),null,{timeout:39000});await el('.answer').scrollIntoViewIfNeeded()},'20c')
 console.log('LOCAL ACTUAL',await el('.answer').innerText())
 await cue(45,async()=>{await point(el('.answer'));assert.deepEqual(before,await state());await tab('log');await type(keyword(),'记录 B')})
 console.log('PASS model did not change snapshot')
 await cue(46,async()=>{await tab('work');await type(field('title'),'按分类筛选图书');await type(field('owner'),'示例乙')})
 await cue(47,async()=>{await save('登记任务');await type(keyword(),'示例乙')},'filter')
 await cue(48,async()=>{await tab('summary');await download()},'19a')
 await stop();await page(true)
 await cue(49,async()=>{await enter();assert.ok(await p.evaluate(()=>navigator.maxTouchPoints>0))},'phone-start')
 await cue(50,async()=>{await type(keyword(),'示例乙');await el('article').scrollIntoViewIfNeeded()})
 await cue(51,()=>one('登记缺陷','分类为空时未显示提示'),'phone-issue')
 await cue(52,async()=>{await tab('bugs');await el('[aria-label="筛选类型"]').selectOption('待复测')},'phone-bugs')
 await cue(53,async()=>{await leave();await enter(false);await tab('bugs')})
 await cue(54,()=>one('关闭缺陷','触控复测已出现分类提示'),'phone-fixed')
 await cue(55,async()=>{await tab('log');await type(keyword(),'分类')},'phone-log')
 await cue(56,async()=>{await tab('summary');await download()},'phone-count')
 await cue(57,async()=>{await tab('work');await tab('criterion');await tab('scenario')},'phone-check')
 await stop();await page()
 await cue(58,async()=>{await enter();await tab('bugs');await el('[aria-label="筛选类型"]').selectOption('已关闭')},'both')
 await cue(59,async()=>{await tab('summary');await download()},'final')
 await cue(60,async()=>{await tab('log');await type(keyword(),'记录 B');await leave()},'exit')
 assert.deepEqual(errors,[])
 console.log('PASS desktop and touch workflow, 0 page errors')
 if(record){await stop();fs.writeFileSync(film+'/timeline.json',JSON.stringify(timeline))}
 await stop()
 await mobileMatrix(browser,base,folder)
}
try{await run()}catch(e){
 if(p&&!p.isClosed())await snap('failure').catch(()=>{})
 console.log('page errors',errors)
 throw e
}finally{await stop().catch(()=>{});await browser?.close()}
