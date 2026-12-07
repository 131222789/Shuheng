/* Stage 7.0: top mobile controls, separate from book DOM. */
(function(root){
'use strict';
const paths={orientation:'M5 3h8a1 1 0 0 1 1 1v5m-4 12H5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zm6-10h10v8H10z',back:'M19 12H5m7-7-7 7 7 7',prev:'m15 5-7 7 7 7',next:'m9 5 7 7-7 7',close:'m6 6 12 12M18 6 6 18',toc:'M8 6h13M8 12h13M8 18h13M3 6h.1M3 12h.1M3 18h.1',bookmark:'M6 3h12v18l-6-4-6 4z',highlight:'m5 15 11-11 4 4L9 19H5zM3 21h18',search:'M20 20l-5-5M16 10a6 6 0 1 1-12 0 6 6 0 0 1 12 0',type:'M4 5h16M12 5v14m-4 0h8',mode:'M3 5h7a2 2 0 0 1 2 2v13a2 2 0 0 0-2-2H3zm18 0h-7a2 2 0 0 0-2 2v13a2 2 0 0 1 2-2h7z',globe:'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20M2 12h20M12 2c-6 5-6 15 0 20 6-5 6-15 0-20',settings:'M4 6h16M4 12h16M4 18h16M9 3v6m6 0v6m-6 0v6',ink:'M4 20l4-1L20 7l-4-4L4 15zM14 5l4 4',navigation:'M4 5h16M4 12h16M4 19h16M8 2 4 5l4 3M16 9l4 3-4 3',metadata:'M5 3h14v18H5zM8 7h8M8 11h8M8 15h5',minus:'M5 12h14',plus:'M5 12h14M12 5v14'};
const items=[['toc','目录','toc'],['bookmark','书签','bookmarks'],['highlight','高亮','highlights'],['search','搜索','search'],['type','排版','format'],['mode','阅读模式','mode'],['navigation','导航','navigation'],['metadata','书籍信息','metadata'],['globe','查询','lookup'],['settings','设置','settings']];
function clamp(n){return Number.isFinite(n)?Math.min(1,Math.max(0,n)):0;}
function createHistory(key=position=>typeof position==='string'&&position.startsWith('epubcfi(/')?position:null){
  let entries=[],i=-1,moving=false;
  return {
    record(position,replace){
      const id=key(position);
      if(!id||moving)return;
      const entry={position,id};
      if(i<0){entries=[entry];i=0;}
      else if(replace){entries[i]=entry;}
      else if(entries[i].id!==id){
        entries.splice(i+1);entries.push(entry);i++;
        if(entries.length>200){entries.shift();i--;}
      }
    },
    can(d){return !moving&&i+d>=0&&i+d<entries.length;},
    move(d,go){
      if(!this.can(d))return false;
      const old=i;
      i+=d;
      const finish=ok=>{moving=false;if(!ok)i=old;return !!ok;};
      try{
        const result=go(entries[i].position);
        if(!result?.then)return finish(result);
        moving=true;
        return result.then(finish,error=>{finish(false);throw error;});
      }catch(error){finish(false);throw error;}
    }
  };
}
function element(tag,text,style){const e=document.createElement(tag);if(text!=null)e.textContent=text;if(style)e.style.cssText=style;return e;}
function icon(name){const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');svg.setAttribute('viewBox','0 0 24 24');svg.setAttribute('width','23');svg.setAttribute('height','23');svg.setAttribute('aria-hidden','true');const p=document.createElementNS(svg.namespaceURI,'path');p.setAttribute('d',paths[name]);p.setAttribute('fill','none');p.setAttribute('stroke','currentColor');p.setAttribute('stroke-width','1.7');p.setAttribute('stroke-linecap','round');p.setAttribute('stroke-linejoin','round');svg.append(p);return svg;}
function button(name,label,fn,show=true){const b=element('button',null,'appearance:none;border:0;background:transparent;color:inherit;font:inherit;min-width:44px;min-height:44px;padding:6px;display:flex;align-items:center;justify-content:center;gap:4px;cursor:pointer;flex-direction:column;border-radius:8px;box-sizing:border-box;');b.type='button';b.title=label;b.setAttribute('aria-label',label);if(name)b.append(icon(name));if(show)b.append(element('span',label,'font-size:12px;line-height:1.25;color:inherit;'));else if(name)root.PortSecondary?.hint(b,label);b.addEventListener('click',fn);return b;}
const menuCSS=`
.sh-mobile-actions{display:grid;grid-template-columns:repeat(var(--sh-portrait-columns,4),minmax(0,1fr));gap:4px;border-top:1px solid var(--sh-reader-line,#aaa);padding-top:8px}
.sh-mobile-main .sh-menu-progress{min-width:0}
.sh-mobile-format select{min-width:0}
@media(min-width:600px){
 #book-overlay>.sh-mobile-main,#book-overlay>.sh-mobile-format{margin-inline:auto;max-width:900px}
 .sh-mobile-main{display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1fr);column-gap:16px}
 .sh-mobile-main .sh-mobile-actions{grid-column:1/-1;grid-template-columns:repeat(var(--sh-menu-actions),minmax(0,1fr))}
 .sh-mobile-main .sh-session-stats{grid-column:1/-1}
 .sh-mobile-format{display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1fr);column-gap:16px}
 .sh-mobile-format .sh-menu-heading,.sh-mobile-format .sh-format-wide{grid-column:1/-1}
}
`;
function installMenuStyle(){
 if(document.getElementById('sh-mobile-menu-css'))return;
 const style=element('style',menuCSS);
 style.id='sh-mobile-menu-css';
 document.head.append(style);
}
const rowStyle='display:flex;align-items:center;gap:5px;';
function panel(container,title,close,back,backLabel='返回书库'){
 installMenuStyle();
 const box=element('section',null,'box-sizing:border-box;width:100%;max-height:100%;overflow:auto;overscroll-behavior:contain;padding:8px 12px 12px;background:var(--sh-reader-bg,#f5f0e6);color:var(--sh-reader-fg,#302c27);box-shadow:0 3px 12px #0003;border-radius:0 0 14px 14px;font:15px system-ui,sans-serif;color-scheme:var(--sh-reader-mode,light);');
 box.setAttribute('role','dialog');box.setAttribute('aria-label',title);box.addEventListener('click',e=>e.stopPropagation());
 const top=element('div',null,rowStyle+'min-width:0');
 top.className='sh-menu-heading';
 if(back)top.append(button('back',backLabel,back,false));
 const t=element('div',title,'flex:1;min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:600;');
 top.append(t,button('close','关闭',close,false));box.append(top);container.append(box);
 return box;
}
let sessionStats=null;
function setSessionStats(key,text){if(!root.portBook||root.portBook.key!==key||typeof text!=='string')return;sessionStats={key,text};const line=document.querySelector('.sh-session-stats');if(line)line.textContent=text;}
function renderMain(container,opts){
 const box=panel(container,opts.title,opts.close,opts.library,opts.backLabel);
 box.classList.add('sh-mobile-main');
 if(opts.tabs){const heading=box.firstElementChild;heading.insertBefore(button('mode','已打开的书籍',opts.tabs,false),heading.lastElementChild);}
 if(opts.crossBack){const heading=box.firstElementChild;heading.insertBefore(button('prev','返回来源书籍',opts.crossBack,false),heading.lastElementChild);}
 if(opts.orientation){
  const heading=box.firstElementChild;
  heading.insertBefore(button('orientation','屏幕方向',opts.orientation,false),heading.lastElementChild);
 }
 const row=element('div',null,rowStyle);row.className='sh-menu-progress';
 const back=button('prev','后退阅读位置',()=>opts.history(-1),false),next=button('next','前进阅读位置',()=>opts.history(1),false);
 for(const [b,d] of [[back,-1],[next,1]]){b.disabled=!opts.canHistory(d);if(b.disabled)b.style.opacity='.35';}
 const range=element('input',null,'min-width:0;flex:1;accent-color:var(--sh-reader-accent,currentColor);height:36px;');
 range.type='range';range.min='0';range.max='1000';range.step='1';range.value=String(Math.round(clamp(opts.progress)*1000));range.setAttribute('aria-label','阅读进度');
 const percent=element('button',`${Math.round(Number(range.value)/10)}%`,'border:0;background:transparent;color:inherit;min-height:44px;min-width:44px;font:inherit;padding:0;');
 percent.type='button';percent.title='跳转至指定位置';percent.setAttribute('aria-label','跳转至指定位置');
 percent.onclick=opts.goto;range.disabled=percent.disabled=opts.ready===false;
 range.oninput=()=>{percent.textContent=`${Math.round(Number(range.value)/10)}%`;};range.onchange=()=>opts.jump(Number(range.value)/1000);
 row.append(back,range,next,percent);box.append(row);
 const grid=element('div');grid.className='sh-mobile-actions';
 const actions=opts.actions.ink?[...items,['ink','手写批注','ink']]:items;
 grid.style.setProperty('--sh-menu-actions',String(actions.length));
 if(opts.actions.ink)grid.style.setProperty('--sh-portrait-columns','3');
 for(const [i,label,key] of actions){
  const b=button(i,label,opts.actions[key]);b.disabled=typeof opts.actions[key]!=='function';
  if(b.disabled)b.style.opacity='.35';
  grid.append(b);
 }
 box.append(grid);
 const stats=element('div',sessionStats&&sessionStats.key===root.portBook?.key?sessionStats.text:(opts.statsDefault||'本次阅读 0秒'),'font-size:12px;line-height:20px;text-align:center;white-space:normal;overflow-wrap:anywhere;color:var(--sh-reader-muted,currentColor);margin-top:4px;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;');
 stats.className='sh-session-stats';box.append(stats);return box;
}
/* Stage 7.1: bounded quick-format preferences. User CSS is kept separately. */
const formatThemes=[
  {id:'shuheng-white',name:'白色',background:'#FFFFFF',foreground:'#292929',link:'#255B91'},
  {id:'shuheng-paper',name:'暖纸',background:'#F5F0E6',foreground:'#302C27',link:'#345D4B'},
  {id:'shuheng-green',name:'浅绿',background:'#DCE7D9',foreground:'#344438',link:'#345D4B'},
  {id:'shuheng-night',name:'夜间',background:'#242424',foreground:'#D1D1D1',link:'#90BDDF'}
];
const generic={serif:'serif',sans:'sans-serif',mono:'monospace'};
function bounded(v,min,max,fallback){return typeof v==='number'&&Number.isFinite(v)?Math.max(min,Math.min(max,v)):fallback;}
const special=['@original','@system','@advanced'];
function validFamily(n){return typeof n==='string'&&n.trim()===n&&n.length>0&&n.length<=160&&!/[\x00-\x1f\x7f]/.test(n)&&!n.startsWith('@')&&!/^(serif|sans-serif|sans|mono|monospace|system-ui|cursive|fantasy|default|inherit|initial|unset|revert)(-|$)/i.test(n);}
function normalizeFormat(q){q=q&&typeof q==='object'?q:{};return {font:['original','serif','sans-serif','monospace'].includes(q.font)?q.font:'original',direct:special.includes(q.direct)||validFamily(q.direct)?q.direct:null,spacing:typeof q.spacing==='number'&&q.spacing>=1&&q.spacing<=2.4?Math.round(q.spacing*10)/10:null};}
function cleanCatalog(catalog,validName=validFamily){
  const rows=new Map(),used=new Set();
  for(const row of Array.isArray(catalog)?catalog:[]){
    if(!row||!validName(row.name)||rows.has(row.name)||!Array.isArray(row.faces))continue;
    const faces=[];
    for(const f of row.faces){
      if(!f||typeof f.id!=='string'||!/^\d{1,6}$/.test(f.id)||used.has(f.id)||
          !Number.isInteger(f.weight)||f.weight<100||f.weight>900||typeof f.italic!=='boolean')continue;
      if(f.maxWeight!==undefined&&(!Number.isInteger(f.maxWeight)||f.maxWeight<f.weight||f.maxWeight>900))continue;
      if(f.version!==undefined&&(typeof f.version!=='string'||!/^[a-f0-9]{64}$/.test(f.version)))continue;
      faces.push(f);used.add(f.id);
      if(faces.length===4)break;
    }
    if(faces.length)rows.set(row.name,faces);
  }
  return rows;
}
function fontNames(catalog){return [...cleanCatalog(catalog).keys()];}
function selection(q,settings,catalog){q=normalizeFormat(q);if(q.direct&&special.includes(q.direct))return q.direct;if(q.direct&&cleanCatalog(catalog).has(q.direct))return q.direct;if(q.direct)return '@advanced';const s=settings||{};return q.font!=='original'||s.standard_font||s.serif_family||s.sans_family||s.mono_family?'@advanced':'@original';}
function fontFaceCSS(alias,face,descriptors=''){
  const weight=face.maxWeight>face.weight?face.weight+' '+face.maxWeight:face.weight;
  const style=face.italic?'italic':'normal';
  return `@font-face{font-family:"${alias}";src:url("/__system_font__/${face.id}${face.version?'/'+face.version:''}");font-weight:${weight};font-style:${style};font-display:swap;${descriptors}}`;
}
function fontRule(name,rows){
  const faces=rows.get(name);
  if(!faces)return null;
  const alias='ShuhengInstalled_'+faces[0].id;
  return {family:'"'+alias+'"',css:faces.map(face=>'\n'+fontFaceCSS(alias,face)).join('')};
}
function formatCSS(q,original,settings,catalog){q=normalizeFormat(q);const rows=cleanCatalog(catalog),s=settings||{},mode=selection(q,s,catalog);const parts=[];let faces='',family='';
  if(mode==='@system')family='system-ui,sans-serif';
  else if(mode==='@advanced'){
    const legacy={'serif':'serif','sans-serif':'sans','monospace':'mono'}[q.font];const type=Object.prototype.hasOwnProperty.call(generic,s.standard_font)?s.standard_font:legacy||'serif';
    // Use the chosen standard category and its mapping as the default.
    // Do not invent fonts if an old mapping is unavailable.
    const selected=fontRule(s[type+'_family'],rows);if(selected){faces+=selected.css;family=selected.family+','+generic[type];}else if(s.standard_font||legacy||s[type+'_family'])family=generic[type];
  }else if(mode!=='@original') {const selected=fontRule(mode,rows);if(selected){faces+=selected.css;family=selected.family+',serif,sans-serif';}}
  if(family)parts.push('font-family:'+family+' !important;');if(q.spacing!==null)parts.push('line-height:'+q.spacing+' !important;');const css=typeof original==='string'?original:'';return parts.length?css+'\n/* Shuheng quick format */'+faces+'\n:where(html,body,p,li,blockquote){'+parts.join('')+'}\n':css;
}
function renderFormat(container,opts){
  const box=panel(container,'排版',opts.close);box.style.maxHeight='100%';
  if(typeof opts.change!=='function'){const r=element('div',null,rowStyle);const size=element('span',String(opts.size)+' px','flex:1;text-align:center;font-size:18px;');const change=d=>{size.textContent=opts.resize(d)+' px';};r.append(button('minus','减小字号',()=>change(-1),false),size,button('plus','增大字号',()=>change(1),false));box.append(r,button('settings','更多排版设置',opts.settings));return box;}
  box.classList.add('sh-mobile-format');
  const q=normalizeFormat(opts.quick),draft={size:bounded(opts.size,8,64,20),font:selection(q,opts.fontSettings,opts.catalog),spacing:q.spacing,left:bounded(opts.left,0,10000,20),right:bounded(opts.right,0,10000,20),theme:opts.theme};
  const controlStyle='box-sizing:border-box;min-height:44px;border:1px solid var(--sh-reader-line,#aaa);border-radius:8px;padding:5px 8px;color:inherit;background:var(--sh-reader-field,transparent);font:inherit;';
  if(opts.originalSize&&opts.size===0)draft.size=0;
  const size=element('span','', 'flex:1;text-align:center;font-variant-numeric:tabular-nums;');
  const row=element('div',null,rowStyle);const resize=d=>{const n=Math.min(64,Math.max(8,(draft.size||opts.originalSize)+d));if(n!==draft.size){draft.size=n;update();opts.change({base_font_size:n});}};row.append(element('span','字号','min-width:76px'),button('minus','减小字号',()=>resize(-1),false),size,button('plus','增大字号',()=>resize(1),false));if(opts.originalSize)row.append(button(null,'原书字号',()=>{if(!draft.size)return;draft.size=0;update();opts.change({base_font_size:0});}));box.append(row);
  function field(label,control){const r=element('label',null,rowStyle+'min-height:40px;');r.append(element('span',label,'min-width:76px'),control);box.append(r);}
  if(opts.scopeLabel){const scope=element('div',opts.scopeLabel,'font-size:12px;color:var(--sh-reader-muted);');scope.className='sh-format-wide';box.insertBefore(scope,row);}
  const fonts=element('select',null,controlStyle+'flex:1;min-width:0;');fonts.setAttribute('aria-label','阅读字体');field('字体',fonts);
  const choices=[['@original','原书字体'],['@system','系统默认字体'],['@advanced','使用高级设置'],...fontNames(opts.catalog).map(n=>[n,n])];
  for(const [value,label] of choices){const o=element('option',label);o.value=value;fonts.append(o);}fonts.value=draft.font;
  fonts.onchange=()=>{draft.font=fonts.value;q.font='original';q.direct=draft.font;opts.change({shuheng_quick_format:{font:'original',direct:draft.font,spacing:draft.spacing}});};
  if(choices.length===3){const notice=element('div','未能读取系统字体；仍可使用原书或系统默认字体。','font-size:12px;opacity:.75;padding:2px 0;');notice.className='sh-format-wide';box.append(notice);}
  const spacing=element('select',null,controlStyle+'flex:1;min-width:0;');spacing.setAttribute('aria-label','行距');for(const value of ['original',...Array.from({length:15},(_,i)=>(1+i/10).toFixed(1))]){const o=element('option',value==='original'?'原书行距':value+' 倍');o.value=value;spacing.append(o);}spacing.value=draft.spacing===null?'original':draft.spacing.toFixed(1);spacing.onchange=()=>{draft.spacing=spacing.value==='original'?null:Number(spacing.value);opts.change({shuheng_quick_format:{font:q.font,direct:q.direct,spacing:draft.spacing}});};field('行距',spacing);
  const mr=element('div',null,rowStyle);const margin=element('input',null,'min-width:0;flex:1;accent-color:var(--sh-reader-accent,currentColor);height:40px;');margin.type='range';margin.min='0';margin.max='64';margin.step='1';margin.value=String(Math.round((draft.left+draft.right)/2));margin.setAttribute('aria-label','左右边距');const marginText=element('span','','min-width:55px;text-align:right;font-size:12px;');margin.oninput=()=>{marginText.textContent=margin.value+' px';};margin.onchange=()=>{draft.left=draft.right=Number(margin.value);update();opts.change({margin_left:draft.left,margin_right:draft.right});};mr.append(element('span','边距','min-width:76px'),margin,marginText);box.append(mr);
  const themeRow=element('div',null,'display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:4px;padding:3px 0;border-top:1px solid var(--sh-reader-line,#aaa);');const themeButtons=[];themeRow.className='sh-format-wide';
  for(const t of formatThemes){const b=button(null,t.name,()=>{if(draft.theme===t.id)return;draft.theme=t.id;update();opts.change({current_color_scheme:t.id});});const swatch=element('span','Aa','display:flex;justify-content:center;align-items:center;width:30px;height:30px;border-radius:50%;font:14px serif;background:'+t.background+';color:'+t.foreground+';border:1px solid #888;');b.prepend(swatch);themeButtons.push([t,b,swatch]);themeRow.append(b);}box.append(themeRow);
  const foot=element('div',null,rowStyle+'justify-content:space-between;border-top:1px solid var(--sh-reader-line,#aaa);padding-top:2px;');foot.className='sh-format-wide';const more=button('settings','更多排版设置',opts.settings);const done=element('button','完成',controlStyle+'background:var(--sh-reader-fg,#302c27);color:var(--sh-reader-bg,#f5f0e6);min-width:76px;');done.type='button';done.onclick=opts.close;foot.append(more,done);box.append(foot);
  function update(){size.textContent=draft.size?draft.size+' px':'原书';marginText.textContent=draft.left===draft.right?draft.left+' px':draft.left+'/'+draft.right;for(const [t,b,swatch] of themeButtons){const selected=draft.theme===t.id;b.setAttribute('aria-pressed',String(selected));swatch.style.outline=selected?'2px solid var(--sh-reader-accent,currentColor)':'none';swatch.style.outlineOffset='2px';}}
  update();return box;
}
function renderMode(container,opts){
  const box=panel(container,'阅读模式',opts.close);
  const actions=opts.actions||[
    [(opts.flow?'● ':'○ ')+'连续滚动',()=>opts.mode(true)],
    [(opts.flow?'○ ':'● ')+'分页阅读',()=>opts.mode(false)],
    [(opts.reference?'关闭':'开启')+'参考模式',opts.toggleReference],
    ...(opts.flow?[[(opts.auto?'停止':'开始')+'自动滚动',opts.toggleAuto]]:[])
  ];
  for(const [label,fn] of actions){
    const b=button(null,label,fn);b.style.width='100%';b.style.alignItems='start';b.style.borderTop='1px solid var(--sh-reader-line,#aaa)';box.append(b);
  }
  if(opts.flow && typeof opts.setSpeed==='function'){
    const row=element('label',null,rowStyle+'min-height:44px;border-top:1px solid var(--sh-reader-line,#aaa);');
    const speed=element('input',null,'flex:1;min-width:0;accent-color:var(--sh-reader-accent,currentColor);height:40px;');
    speed.type='range';speed.min='10';speed.max='120';speed.step='1';speed.value=String(bounded(opts.speed,10,120,30));speed.setAttribute('aria-label','自动滚动速度');
    const value=element('span','','min-width:76px;text-align:right;font-size:12px;');
    const update=()=>value.textContent=Math.round(Number(speed.value))+' px/秒';
    speed.oninput=update;speed.onchange=()=>opts.setSpeed(Number(speed.value));update();
    row.append(element('span','滚动速度','font-size:13px;'),speed,value);box.append(row);
  }
  return box;
}
root.PortMobileMenu={setSessionStats,createHistory,clamp,items,panel,button,renderMain,renderFormat,renderMode,formatThemes,normalizeFormat,formatCSS,fontNames,selection,cleanCatalog,fontFaceCSS};
})(typeof window==='undefined'?globalThis:window);
