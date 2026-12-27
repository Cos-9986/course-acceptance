import assert from 'node:assert/strict'
import fs from 'node:fs'
export async function mobileMatrix(browser,base,folder){
 for(const [width,height] of [[320,568],[360,800],[390,844],[430,932],[844,390]]){
  const ctx=await browser.newContext({viewport:{width,height},isMobile:true,hasTouch:true,deviceScaleFactor:1,locale:'zh-CN'})
  try{
   const p=await ctx.newPage(),errors=[]
   p.setDefaultTimeout(5000)
   p.on('pageerror',e=>errors.push(e.message))
   const tap=name=>p.getByRole('button',{name,exact:true}).first().tap()
   const first=x=>p.locator(x).first()
   const wait=x=>p.waitForFunction(s=>document.querySelector('#msg')?.textContent.includes(s),x)
   await p.goto(base)
   await first('.login input').fill(process.env.AUTHOR_PIN)
   await tap('进入工作台')
   await first('#t').fill('触控'+width+'边界'+ 'W'.repeat(61))
   await first('#o').fill('模拟'+width)
   await tap('登记任务');await wait('登记任务成功')
   await first('input[name="problem"]').fill('触控边界 '+width)
   await tap('登记缺陷');await wait('登记缺陷成功')
   await tap('登记成果');await wait('必须填写')
   for(const key of ['work','bugs','log','plan','criterion','scenario','decision','summary']){
    await first('[data-tab="'+key+'"]').tap()
    await first('nav .active[data-tab="'+key+'"]').waitFor()
    const measure=await p.evaluate(()=>[document.documentElement.scrollWidth-innerWidth,Math.min(...Array.from(document.querySelectorAll('nav button'),b=>b.getBoundingClientRect().height)),navigator.maxTouchPoints])
    assert.ok(measure[0]<=0&&measure[1]>=44&&measure[2]>0,key+': '+measure)
    await p.screenshot({path:folder+'/touch-'+width+'-'+key+'.png'})
   }
   const dl=p.waitForEvent('download')
   await tap('导出 JSON 快照')
   const data=JSON.parse(fs.readFileSync(await (await dl).path(),'utf8'))
   assert.equal(data.tasks[0].owner,'模拟'+width)
   assert.equal(data.issues[0].work_id,data.tasks[0].id)
   assert.deepEqual(errors,[])
   console.log('PASS touch',width,height,'8 tabs, 44px nav, no overflow, download, empty rejection, 0 errors')
  }finally{await ctx.close()}
 }
}
