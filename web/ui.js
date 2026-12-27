const {createApp,ref,computed}=Vue;
const app=createApp({
 setup(){
  const tabs={work:'任务',plan:'进度计划',criterion:'验收清单',scenario:'测试用例',bugs:'缺陷复测',decision:'评审',log:'成果历史',summary:'统计导出'};
  const s=ref(null),tab=ref('work'),order=ref('按日期'),result=ref('全部用例');
  const msg=ref(''),error=ref(false),query=ref(''),kind=ref(''),busy=ref(false);
  const pending=ref(false),answers=ref({});
  const title=id=>s.value.tasks.find(t=>t.id===id)?.title;
  const children=t=>s.value[tab.value].filter(x=>x.work_id===t.id);
  const plan=t=>s.value.plan.find(x=>x.work_id===t.id);
  const decision=t=>s.value.decision.find(x=>x.work_id===t.id);
  const author=computed(()=>s.value?.role==='登记员');
  const actions=t=>t.done||decision(t)?.status==='通过'?[]:decision(t)?.status==='待审'?(author.value?['撤回']:['退回','通过']):author.value?['待审']:[];
  // 状态提示与后端校验配合，界面不自行裁决是否放行。
  function next(t){
    if(t.done)return ['log','已完成 · 查依据'];
    const part=k=>s.value[k].filter(x=>x.work_id===t.id);
    if(part('issues').some(x=>!x.resolution))return ['bugs','复测缺陷'];
    const c=part('criterion'),r=part('scenario');
    if(!c.length)return ['criterion','添加验收条件'];
    if(!r.length)return ['scenario','编写用例'];
    if(r.some(x=>x.result!=='通过'))return ['scenario','执行用例'];
    if(c.some(x=>!x.ok))return ['criterion','复核条件'];
    return decision(t)?.status==='通过'?['work','登记成果']:['decision',decision(t)?.status==='待审'?'等待复核':'发起评审'];
  }
  const pin=ref(''),ready=ref(false);
  function go(k){if(busy.value&&s.value)return;tab.value=k;msg.value=query.value=kind.value='';order.value='按日期';result.value='全部用例';window.scrollTo(0,0)}
  async function login(){
    if(busy.value)return;
    busy.value=true;
    try{await api('login',{pin:pin.value});go('work');await refresh()}
    catch(e){error.value=true;msg.value=e.message}
    finally{busy.value=false;pin.value=''}
  }
  async function logout(){
    try{await api('logout',{});s.value=null;answers.value={};go('work')}
    catch(e){msg.value=e.message;error.value=true}
  }
  const late=t=>{
    const now=new Date();
    const today=new Date(now.getTime()-now.getTimezoneOffset()*60000).toISOString().slice(0,10);
    return !t.done&&plan(t)?.due<today;
  };
  const metrics=computed(()=>({'任务总数':s.value.tasks.length,'已登记成果':s.value.tasks.filter(t=>t.done).length,'待复测缺陷':s.value.issues.filter(t=>!t.resolution).length}));
  const filters=computed(()=>tab.value==='work'?['待验收','已登记成果']:tab.value==='bugs'?['待复测','已关闭']:[...new Set(s.value.history.map(x=>x.action))]);
  // 仅过滤视图，下载和统计读取完整快照。
  const rows=computed(()=>{
    const {tasks,issues,history}=s.value;
    const match=(t,k)=>t.toLowerCase().includes(query.value.toLowerCase())&&(!kind.value||kind.value===k);
    if(tab.value==='work')return tasks.filter(t=>match(t.title+' '+t.owner,t.done?'已登记成果':'待验收'));
    if(tab.value==='bugs')return issues.filter(t=>match(title(t.work_id)+t.problem+t.resolution,t.resolution?'已关闭':'待复测'));
    if(tab.value==='log')return history.filter(t=>match(title(t.work_id)+t.action+t.note,t.action));
    if(tab.value==='plan'){
      const rank=t=>order.value==='紧急优先'&&plan(t)?.priority==='紧急'?0:1;
      return tasks.filter(t=>order.value!=='只看逾期'||late(t)).sort((a,b)=>rank(a)-rank(b)||(plan(a)?.due||'9999-12-31').localeCompare(plan(b)?.due||'9999-12-31'));
    }
    return tasks;
  });
  const totals=computed(()=>[...new Set(s.value.tasks.map(t=>t.owner))].map(owner=>{
    const items=s.value.tasks.filter(t=>t.owner===owner);
    return {owner,count:items.length,done:items.filter(t=>t.done).length};
  }));
  async function api(path,data){
    let r;
    try{
      const signal=AbortSignal.timeout(path==='review'?40000:12000);
      r=await fetch('/'+path,data?{signal,method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)}:{signal});
    }catch(e){throw Error('连接或等待失败。请先刷新核对记录，避免重复提交。')}
    if(r.status===401){s.value=null;answers.value={}}
    const value=await r.json();
    if(!r.ok)throw Error(value);
    return value;
  }
  async function refresh(){
    try{s.value=await api('state');msg.value='';error.value=false}
    catch(e){msg.value=e.message;error.value=true}
    finally{ready.value=true}
  }
  async function save(event,path,extra,label){
    if(busy.value)return;
    if(path==='drop'&&!confirm('移除此验收条件？原事件会留在历史中，已有评审将失效。'))return;
    const form=event.target;
    busy.value=true;msg.value='';error.value=false;
    try{
      const revision=s.value.tasks.find(t=>t.id===extra.id)?.revision;
      await api(path,{...Object.fromEntries(new FormData(form)),...extra,revision});
      if(path!=='plan')form.reset();
      if(path==='add')query.value=kind.value='';
      await refresh();if(!error.value)msg.value=label+'成功';else msg.value='已保存，请重新载入记录';
    }catch(e){error.value=true;msg.value=e.message}
    finally{busy.value=false}
  }
  async function suggest(id){
    if(pending.value)return;
    pending.value=true;answers.value[id]='正在生成…';
    try{answers.value[id]=await api('review',{id})}
    catch(e){answers.value[id]=e.message}
    finally{pending.value=false}
  }
  function download(){
    const a=document.createElement('a');
    const {role,ai,...records}=s.value;
    a.href=URL.createObjectURL(new Blob([JSON.stringify(records,null,2)],{type:'application/json'}));
    a.download='验收记录.json';a.click();
    error.value=false;msg.value='已请求下载 · '+records.tasks.length+' 项任务，'+records.history.length+' 条历史';setTimeout(()=>URL.revokeObjectURL(a.href),1000);
  }
  refresh();
  return {author,login,logout,go,next,ready,pin,s,tabs,tab,order,result,query,kind,metrics,filters,rows,children,plan,decision,actions,late,title,totals,refresh,save,download,msg,error,busy,suggest,pending,answers};
 }
});
app.component('entry-form',{
 props:['task','path','extra','label','hint'],
 template:`<form class="row" @submit.prevent="$root.save($event,path,{id:task,...extra},label)">
 <input :name="({issue:'problem',resolve:'resolution',finish:'evidence',reopen:'reason'})[path]||'note'" :placeholder="hint" maxlength="250">
 <button :disabled="$root.busy">{{label}}</button></form>`
});
app.mount('#app');
