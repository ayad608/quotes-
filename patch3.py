import io
p='/tmp/quotes/index.html'
s=io.open(p,encoding='utf-8').read()
fails=[]
def rep(old,new,count=1):
    global s
    c=s.count(old)
    if c!=count:
        fails.append((old[:60].replace('\n','\\n'),c));return
    s=s.replace(old,new,count)

# 1) MIG state global
rep("let LOCAL_SNAP=null;","let LOCAL_SNAP=null;\nlet MIG={on:false,done:0,total:0,failed:0,err:''};")

# 2) cloudSet via pushRecord
rep("""async function cloudSet(col,rec){
  try{
    let data=clean(rec);
    if(col==='moves'){data.by=FB.uid;data.byName=meName();data.at=FB.api.serverTimestamp();data.qty=toNum(data.qty)}
    else{data.by=data.by||FB.uid;data.byName=data.byName||meName();if(!data.at)data.at=Date.now()}
    if(col==='meta'){delete data.id;await FB.api.setDoc(FB.api.doc(FB.db,'meta',rec.id||'settings'),data)}
    else await FB.api.setDoc(FB.api.doc(FB.db,col,rec.id),data);
    syncOk();
  }catch(e){syncError(e)}
}""","""async function pushRecord(col,rec){
  try{
    let data=clean(rec);
    if(col==='moves'){
      data.by=FB.uid;data.byName=meName();data.at=FB.api.serverTimestamp();
      data.qty=toNum(data.qty);if(!data.type)data.type='in';
      data.note=String(data.note==null?'':data.note).slice(0,300);
      if(!data.date)data.date=today();
    }else if(col==='meta'){delete data.id}
    else{data.by=data.by||FB.uid;data.byName=data.byName||meName();if(!data.at)data.at=Date.now()}
    if(col==='meta')await FB.api.setDoc(FB.api.doc(FB.db,'meta',rec.id||'settings'),data);
    else await FB.api.setDoc(FB.api.doc(FB.db,col,rec.id),data);
    return true;
  }catch(e){console.error('push failed',col,rec&&rec.id,e);return false}
}
async function cloudSet(col,rec){
  const ok=await pushRecord(col,rec);
  if(ok){syncOk()}
  else{FB.err='write';toast('تعذر الحفظ على السحابة. اتأكد من النت وحاول تاني.')}
}""")

# 3) migration rewrite
old_start=s.index("async function migrateLocal(){")
old_end=s.index("/* ============ auth gate UI ============ */")
new_mig = """async function migrateLocal(){
  const L=LOCAL_SNAP;if(!L)return;
  const key='quotes-migrated-'+FIREBASE_CONFIG.projectId;
  const has=L.customers.length||L.quotes.length||L.ledger.length||L.warehouses.length||L.items.length||L.moves.length;
  if(!has){try{localStorage.setItem(key,'empty')}catch(e){}MIG={on:false};return}
  if(!FB.me||FB.me.role!=='owner'){MIG={on:false};toast('البيانات على السحابة فاضية. أول رفع بيتعمل من حساب المالك.');return}
  if(localStorage.getItem(key)==='done'){MIG={on:false};return}
  const total=COLS.reduce((a,c)=>a+((L[c]||[]).length),0)+1;
  MIG={on:true,done:0,total:total,failed:0,err:''};
  softRender();
  let fail=0,done=0;
  for(const col of COLS){
    for(const r of (L[col]||[])){
      const ok=await pushRecord(col,r);
      done++;if(!ok)fail++;
      MIG.done=done;MIG.failed=fail;
      if(done%8===0)softRender();
    }
  }
  await migratePhotos(L);
  if(!fail){
    const okS=await pushRecord('meta',{id:'settings',...L.settings});
    done++;MIG.done=done;
    if(!okS)fail++;
  }
  if(fail){
    MIG={on:true,done:done,total:total,failed:fail,err:'فيه '+dig(fail)+' سجل ما اترفعش. بياناتك لسه على الموبايل ومش ضايعة.'};
    toast('الرفع وقف في النص. اضغط إعادة المحاولة.');
  }else{
    try{localStorage.setItem(key,'done')}catch(e){}
    MIG={on:false};
    toast('تم رفع بيانات الموبايل على السحابة');
  }
  softRender();
}
function migHTML(){
  const p=MIG.total?Math.min(100,Math.round(MIG.done*100/MIG.total)):0;
  return `<div class="wrap"><div class="card" style="margin-top:46px;text-align:center">
   <h2>بنرفع بيانات موبايلك على السحابة</h2>
   <div class="note">${dig(MIG.done)} من ${dig(MIG.total)}</div>
   <div style="height:10px;background:#dbe6ec;border-radius:6px;overflow:hidden;margin:14px 0"><div style="height:100%;width:${p}%;background:#0a6c8b"></div></div>
   ${MIG.failed?`<div class="warnbox">${esc(MIG.err||'')}</div>
   <div class="btns"><button class="btn pri" data-act="migRetry">إعادة المحاولة</button></div>
   <div class="note">متسيبش الصفحة قبل ما الرفع يخلص.</div>`:'<div class="note">متقفلش البرنامج دلوقتي. العملاء والعروض والأرصدة بتترفع مرة واحدة.</div>'}
  </div></div>`;
}

"""
s = s[:old_start] + new_mig + s[old_end:]

# 4) settings snapshot clears MIG
rep("    if(snap.exists())S.settings=normSettings(snap.data());","    if(snap.exists()){S.settings=normSettings(snap.data());MIG={on:false}}")

# 5) render gate for migration
rep("    if(AUTH.state!=='ready'&&AUTH.state!=='local'){$('#app').innerHTML=gateHTML();return}",
    "    if(AUTH.state!=='ready'&&AUTH.state!=='local'){$('#app').innerHTML=gateHTML();return}\n    if(MIG.on&&AUTH.state==='ready'){$('#app').innerHTML=migHTML();return}")

# 6) optimistic MIG before sync
rep("    AUTH={state:'ready',err:'',busy:false};\n    render();startSync();","""    AUTH={state:'ready',err:'',busy:false};
    try{
      const L=LOCAL_SNAP,key='quotes-migrated-'+FIREBASE_CONFIG.projectId;
      if(L&&(L.customers.length||L.quotes.length||L.ledger.length||L.warehouses.length||L.items.length||L.moves.length)&&localStorage.getItem(key)!=='done')MIG={on:true,done:0,total:0,failed:0,err:''};
    }catch(e){}
    render();startSync();""")

# 7) acts retry
rep("  doLogin(){doLogin()},","  doLogin(){doLogin()},\n  migRetry(){migrateLocal()},")

io.open(p,'w',encoding='utf-8').write(s)
print('FAILS',fails)
