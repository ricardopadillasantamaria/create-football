(function(){
try{
  var st=JSON.parse(localStorage.getItem('cf.pin'))||{};
  return (st.pins||[]).map(function(p){
    var m=null;try{m=MM.get(p.id)}catch(e){}
    if(!m)return null;
    var s=sc(m),ph=s.ph,h=team(m.home),a=team(m.away);
    function t(x){x=x||{};return{n:String(x.short||x.name||'?').slice(0,3).toUpperCase(),c:x.c1||'#555555',
      img:typeof x.img==='string'&&x.img.indexOf('data:image/')===0&&x.img.indexOf('data:image/svg')!==0?x.img:''}}
    var goals={h:[],a:[]};
    if(ph.st!=='prog')ph.s.ev.forEach(function(e){
      if(e.t!=='g'||e.p>ph.p)return;
      goals[e.side==='h'?'h':'a'].push(evName(e)+' '+evLabel(e.p,ph.s.a1,ph.s.et?ph.s.a2:null)+(e.pen?' (P)':''))});
    return{id:p.id,home:t(h),away:t(a),
      time:ph.st==='prog'?'Inicio':ph.st==='live'?minText(ph):'Final',
      score:ph.st==='prog'?hm(new Date(m.start)):s.h+' - '+s.a,
      gh:goals.h.join('\n'),ga:goals.a.join('\n')};
  }).filter(Boolean);
}catch(e){return[]}
})()
