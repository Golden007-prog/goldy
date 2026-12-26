(() => {
  'use strict';
  const $ = selector => document.querySelector(selector);
  const all = selector => Array.from(document.querySelectorAll(selector));
  const root = document.documentElement;
  const preference = matchMedia('(prefers-reduced-motion: reduce)');
  const glyphs = {
    G:[62,127,99,96,111,111,99,127,62], O:[62,127,99,99,99,99,99,127,62],
    L:[96,96,96,96,96,96,96,127,127], D:[124,126,103,99,99,99,103,126,124],
    Y:[99,99,99,54,54,28,28,28,28], S:[63,127,96,126,63,3,3,127,126],
    E:[127,127,96,126,126,96,96,127,127], V:[99,99,99,99,99,54,54,28,8],
    N:[99,99,115,115,123,111,103,99,99], A:[28,62,119,99,99,127,127,99,99],
    U:[99,99,99,99,99,99,99,127,62], R:[126,127,99,99,127,126,108,102,99],
    I:[126,126,24,24,24,24,24,126,126], C:[62,127,99,96,96,96,99,127,62]
  };
  const svgNS = 'http://www.w3.org/2000/svg';
  function node(type, attrs) {
    const n = document.createElementNS(svgNS, type);
    for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, String(v));
    return n;
  }
  all('[data-pixel]').forEach((el, index) => {
    const rows = el.dataset.pixel.split('|');
    const w = Math.max(...rows.map(r => r.length)) * 8 - 1;
    const h = 10 * rows.length - 1;
    const svg = node('svg', {viewBox: '0 0 ' + w + ' ' + h, preserveAspectRatio:'none', 'aria-hidden':'true', focusable:'false'});
    const grad = node('linearGradient', {id:'ice' + index, x1:0, y1:0, x2:0, y2:1});
    ['#d9ecff','#88beff','#468cf5'].forEach((color, i) => grad.append(node('stop', {offset:i/2,'stop-color':color})));
    const defs = node('defs', {});
    defs.append(grad);
    svg.append(defs);
    let pathCount = 0;
    rows.forEach((row, line) => Array.from(row).forEach((letter, col) => {
      let d = '';
      glyphs[letter].forEach((bits,y) => {
        let x = 0;
        while(x < 7){
          if(!(bits & (64 >> x))) { x++; continue; }
          const start = x;
          while(x < 7 && (bits & (64 >> x))) x++;
          d += 'M' + (col*8+start) + ' ' + (line*10+y) + 'h' + (x-start) + 'v1h-' + (x-start) + 'Z';
        }
      });
      const group = node('g', {style:'--n:' + pathCount++});
      group.append(node('path', {d, fill:'url(#ice' + index + ')'}));
      svg.append(group);
    }));
    el.setAttribute('aria-label',el.textContent);
    el.replaceChildren(svg);
  });

  const menu = $('#menu');
  function nav(open) {
    $('#nav').classList.toggle('open',open);
    menu.setAttribute('aria-expanded',String(open));
    menu.setAttribute('aria-label',open?'Close menu':'Open menu');
  }
  menu.addEventListener('click',()=>nav(menu.getAttribute('aria-expanded')!=='true'));
  $('#nav').addEventListener('click',()=>nav(false));
  document.addEventListener('keydown', e => {
    if(e.key==='Escape' && menu.getAttribute('aria-expanded')==='true'){nav(false);menu.focus();}
  });
  document.addEventListener('click', e => { if(!e.target.closest('header')) nav(false); });

  const goals = [
    ['Read more books','I can’t understand this sentence.','Read the sentence aloud or let Goldy use accessible text from Kindle or your browser. Hear a simpler explanation in your language.'],
    ['Hit the gym','Missed gym today.','Keep the sessions you finished. Goldy moves your next workout to a free day and accounts for upcoming events.'],
    ['Save more money','Remind me to check an offer on Friday at 6 pm.','Compare your local quote with online prices you enter. Include delivery fees, discounts and pack sizes before choosing where to buy.'],
    ['Learn a new skill','Remind me to learn video editing on Saturday at 10 am.','Open a guided lesson and try a first edit. Mark your progress or choose a different track, from AI to finance.'],
    ['Stop procrastinating','Start focus for 25 minutes.','Give your next task a deadline. Goldy tracks time you actually spend in focus and suggests a next step for your chosen goal.'],
    ['Call family more','Remind me to call my mother on Sunday at 5 pm.','Make time to talk, or prepare a WhatsApp greeting. Your draft stays in Goldy until you’re ready to share it.'],
    ['Post more online','Remind me to draft a social post on Wednesday at 12 pm.','Save an idea offline, polish it when you like and queue it for a particular day. You decide when it goes live.']
  ];
  const quotes = [
    'Remind me to read a chapter on Monday at 7 pm.',
    'मुझे सोमवार को शाम ७ बजे किताब पढ़ना याद दिलाना।',
    'আমাকে সোমবার সন্ধ্যা ৭ টায় বই পড়তে মনে করিয়ে দাও।',
    'Mujhe somvar ko shaam 7 baje kitab padhna yaad dilana.'
  ];
  const goalButtons=all('.goal-index button'),langButtons=all('.langs button');
  let goal=0, paused=preference.matches;
  const activate = (items,i) => items.forEach((item,n)=>item.setAttribute('aria-pressed',String(n===i)));
  function showGoal(n) {
    goal=(n+goals.length)%goals.length;
    activate(goalButtons,goal);
    const [name,command,description]=goals[goal];
    $('#goal-name').textContent=name;
    $('#utterance').textContent='“'+command+'”';
    $('#effect').textContent=description;
    $('#counter').textContent='0'+(goal+1)+' / 07';
    if(!paused && $('.slide').animate) $('.slide').animate([
      {clipPath:'circle(0% at 12% 12%)',opacity:.35},
      {clipPath:'circle(135% at 12% 12%)',opacity:1}
    ],{duration:540,easing:'cubic-bezier(.22,1,.36,1)'});
  }
  goalButtons.forEach((button,i)=>button.addEventListener('click',()=>showGoal(i)));
  $('#prev').addEventListener('click',()=>showGoal(goal-1));
  $('#next').addEventListener('click',()=>showGoal(goal+1));
  let sx=0,sy=0;
  $('.ask-demo').addEventListener('touchstart',e=>{sx=e.touches[0].clientX;sy=e.touches[0].clientY},{passive:true});
  $('.ask-demo').addEventListener('touchend',e=>{
    const dx=sx-e.changedTouches[0].clientX,dy=sy-e.changedTouches[0].clientY;
    if(Math.abs(dx)>55 && Math.abs(dx)>Math.abs(dy)*1.6) showGoal(goal+Math.sign(dx));
  },{passive:true});
  langButtons.forEach((button,i)=>button.addEventListener('click',()=>{
    activate(langButtons,i);
    $('#quote').lang=button.lang;
    $('#quote').textContent='“'+quotes[i]+'”';
    if(!paused && $('.sample').animate) $('.sample').animate([{opacity:0,transform:'translateY(10px)'},{opacity:1,transform:'translateY(0)'}],{duration:300});
  }));
  for(let i=0;i<35;i++){
    const bar=document.createElement('i');
    bar.style.setProperty('--lag',(-.17*i)+'s');
    bar.style.height=(15+76*Math.sin(Math.PI*i/34)**1.3)+'%';
    $('.wave').append(bar);
  }

  const stage=$('#stage'), air=$('#air'), halo=$('#halo');
  const sky=air.getContext('2d'), ripple=halo.getContext('2d');
  const stars=Array.from({length:66},(_,i)=>({
    x:(i*.61803398875)%1,y:(i*.23156+.15)%1,s:1.3+(i%3),speed:.02+(i%4)*.004
  }));
  let width,height,x=0,y=0,tx=0,ty=0,frame=0,previous=-1,shown=-1;
  let heroVisible=true,phonesVisible=false;
  function resize(){
    const dpr=Math.min(devicePixelRatio||1,1.65);
    width=air.clientWidth;height=air.clientHeight;
    air.width=width*dpr;air.height=height*dpr;sky.setTransform(dpr,0,0,dpr,0,0);
    drawSky(1);
  }
  function drawSky(t){
    sky.clearRect(0,0,width,height);
    for(const [i,star] of stars.entries()){
      const cy=(star.y+1-t*star.speed%1)%1;
      sky.fillStyle='rgba(198,233,255,'+(.09+.34*(1+Math.sin(t*1.3+i))*.5)+')';
      sky.fillRect(star.x*width+Math.sin(t*.25+i)*14,cy*height,star.s,star.s);
    }
    x+=(tx-x)*.075;y+=(ty-y)*.075;
    stage.style.setProperty('--mx',x.toFixed(2)+'px');
    stage.style.setProperty('--my',y.toFixed(2)+'px');
  }
  const states=[['Listening…','“Read 12 pages.”'],['Reading log','12 pages today'],['Listening…','“Start focus.”'],['Focus','25 minutes']];
  function drawSignal(t){
    const round=Math.floor(t/3.8)%states.length;
    if(round!==shown){
      $('#phone-status').textContent=states[round][0];
      $('#phone-line').textContent=states[round][1];shown=round;
    }
    ripple.clearRect(0,0,640,520);
    for(let i=0;i<31;i++){
      const f=i/30,v=f*2-1,angle=t+f*3.5;
      const r=226*Math.sqrt(1-v*v*.94)*(.92+.06*Math.sin(angle*3));
      ripple.beginPath();
      for(let j=0;j<=80;j++){
        const a=j*Math.PI/40,u=Math.cos(a),z=Math.sin(a);
        const px=320+Math.cos(angle)*20+r*u;
        const py=260+v*186+r*(.19*z+.22*u*Math.sin(angle)+.06*(2*u*u-1)*Math.sin(2*angle));
        if(j===0)ripple.moveTo(px,py);else ripple.lineTo(px,py);
      }
      ripple.lineWidth=2;ripple.strokeStyle='rgba(4,15,35,'+(.61+.32*Math.cos(f*10-t*2))+')';ripple.stroke();
    }
  }
  function tick(now){
    frame=0;
    if(document.hidden||paused||(!heroVisible&&!phonesVisible))return;
    if(now-previous>27){
      if(heroVisible)drawSky(now/1000);
      if(phonesVisible)drawSignal(now/1250);
      previous=now;
    }
    frame=requestAnimationFrame(tick);
  }
  function run(){if(!frame)frame=requestAnimationFrame(tick)}
  function motion(){
    root.classList.toggle('paused',paused);
    root.classList.toggle('opt-in',!paused);
    $('#motion').setAttribute('aria-pressed',String(paused));
    $('#motion').setAttribute('aria-label',paused?'Play motion':'Pause motion');
    if(paused){
      all('.reveal').forEach(el=>el.classList.add('arrived'));
      x=tx=0;y=ty=0;drawSky(1);drawSignal(1);
    }else run();
  }
  stage.addEventListener('pointermove',e=>{
    if(paused||e.pointerType==='touch')return;
    const b=stage.getBoundingClientRect();
    tx=((e.clientX-b.left)/b.width-.5)*36;
    ty=((e.clientY-b.top)/b.height-.5)*22;
  });
  stage.addEventListener('pointerleave',()=>{tx=ty=0});
  $('#motion').addEventListener('click',()=>{paused=!paused;motion()});
  preference.addEventListener('change',()=>{paused=preference.matches;motion()});
  document.addEventListener('visibilitychange',run);
  window.addEventListener('resize',resize,{passive:true});
  if('IntersectionObserver' in window){
    const reveal=new IntersectionObserver(records=>records.forEach(r=>{
      if(r.isIntersecting){r.target.classList.add('arrived'); reveal.unobserve(r.target)}
    }),{threshold:.12});
    all('.reveal').forEach(el=>reveal.observe(el));
    const visible=new IntersectionObserver(records=>{for(const r of records){
      if(r.target===stage)heroVisible=r.isIntersecting;else phonesVisible=r.isIntersecting;
    }run()});
    visible.observe(stage);visible.observe(halo);
    root.classList.add('js');
  }
  resize();drawSignal(1);motion();
})();
