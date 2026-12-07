/* Stage 7.3.1: use the active reader scheme for all reader chrome. */
(function(root){'use strict';
function rgb(value,fallback){
  if(typeof value!=='string'||!value.trim()||!CSS.supports('color',value)||/^(currentcolor|inherit|initial|unset|revert|transparent)$/i.test(value.trim()))return fallback;
  const ctx=document.createElement('canvas').getContext('2d');ctx.fillStyle='#000000';ctx.fillStyle=value;ctx.fillRect(0,0,1,1);const a=ctx.getImageData(0,0,1,1).data;
  return a[3]===255?[a[0],a[1],a[2]]:fallback;
}
const hex=c=>'#'+c.map(x=>Math.round(x).toString(16).padStart(2,'0')).join('');
const mix=(a,b,f)=>hex(a.map((x,i)=>x+(b[i]-x)*f));
function palette(s){s=s||{};const bg=rgb(s.background,[245,240,230]),fg=rgb(s.foreground,[48,44,39]);const lum=bg.map(x=>{x/=255;return x<=.04045?x/12.92:((x+.055)/1.055)**2.4;}).reduce((a,x,i)=>a+x*[.2126,.7152,.0722][i],0);return {bg:hex(bg),fg:hex(fg),muted:mix(bg,fg,.74),line:mix(bg,fg,.28),field:mix(bg,fg,.045),surface:mix(bg,fg,.12),link:hex(rgb(s.link,fg)),dark:lum<.18};}
// Keep the native semantic form element as the source of truth, but render
// its option/color chooser inside the reader instead of WebView's system dialog.
const chromeSelector='.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,#flow-ink-toolbar,#sh-ink-toolbar,#sh-ink-list';
let choiceLayer=null,choiceSource=null;
function closeChoice(){if(!choiceLayer)return false;const source=choiceSource;choiceLayer.remove();choiceLayer=null;choiceSource=null;if(source?.isConnected)source.focus({preventScroll:true});return true;}
function showChoice(source){
 if(choiceLayer)closeChoice();
 const make=(tag,text)=>{const e=document.createElement(tag);if(text!=null)e.textContent=text;return e;};
 const layer=make('div'),card=make('section'),head=make('strong'),body=make('div'),footer=make('div');
 layer.className='sh-choice-layer';layer.setAttribute('role','dialog');layer.setAttribute('aria-modal','true');head.id='sh-choice-title';layer.setAttribute('aria-labelledby',head.id);
 const label=source.labels?.[0]?.cloneNode(true);label?.querySelectorAll('select,input,textarea').forEach(el=>el.remove());
 head.textContent=source.getAttribute('aria-label')||label?.textContent?.trim()||(source.tagName==='SELECT'?'选择选项':'选择颜色');
 body.className='sh-choice-body';footer.className='sh-choice-footer';card.append(head,body,footer);layer.append(card);
 const button=(label,fn)=>{const b=make('button',label);b.type='button';b.onclick=fn;return b;};
 const apply=fn=>{closeChoice();if(!source.isConnected)return;fn();source.dispatchEvent(new Event('input',{bubbles:true}));source.dispatchEvent(new Event('change',{bubbles:true}));};
 footer.append(button('取消',closeChoice));let initialFocus;
 if(source.tagName==='SELECT'){
  [...source.options].forEach((option,index)=>{const b=button(option.label,()=>apply(()=>{source.selectedIndex=index;}));b.disabled=option.disabled||option.parentElement?.disabled;b.setAttribute('aria-pressed',String(index===source.selectedIndex));body.append(b);if(index===source.selectedIndex&&!b.disabled)initialFocus=b;});
 }else{
  const preview=make('div'),field=make('input'),status=make('div');preview.className='sh-choice-color';field.type='text';field.value=source.value;field.maxLength=7;field.setAttribute('aria-label','十六进制颜色值');status.setAttribute('role','alert');body.append(preview,field,status);
  const valid=()=>/^#[0-9a-f]{6}$/i.test(field.value.trim());const sliders=[];
  for(const name of ['红','绿','蓝']){const row=make('label',name),slider=make('input');slider.type='range';slider.min='0';slider.max='255';slider.step='1';slider.setAttribute('aria-label',name);row.className='sh-choice-channel';row.append(slider);body.insertBefore(row,status);sliders.push(slider);slider.oninput=()=>{field.value=hex(sliders.map(x=>Number(x.value)));update();};}
  const update=()=>{const value=valid()?field.value.trim():source.value;preview.style.background=value;if(valid())sliders.forEach((x,i)=>x.value=String(parseInt(value.slice(1+2*i,3+2*i),16)));status.textContent='';};field.oninput=update;update();
  const confirm=()=>{if(!valid()){status.textContent='请输入 #RRGGBB 格式的颜色值';return;}const value=field.value.trim();apply(()=>{source.value=value;});};footer.append(button('确定',confirm));field.addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();confirm();}});initialFocus=field;
 }
 layer.addEventListener('click',e=>{e.stopPropagation();if(e.target===layer)closeChoice();});
 layer.addEventListener('keydown',e=>{if(e.key==='Escape'){e.preventDefault();e.stopImmediatePropagation();closeChoice();}else if(e.key==='Tab'){const nodes=[...layer.querySelectorAll('button:not(:disabled),input')];const first=nodes[0],last=nodes[nodes.length-1];if(e.shiftKey&&document.activeElement===first){e.preventDefault();last?.focus();}else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first?.focus();}}});
 document.body.append(layer);choiceLayer=layer;choiceSource=source;(initialFocus||body.querySelector('button:not(:disabled)')||footer.firstChild)?.focus({preventScroll:true});initialFocus?.scrollIntoView({block:'nearest'});
}
function bindChoices(){
 const control=e=>{const c=e.target.closest?.('select,input[type=color]');return c&&!c.disabled&&!c.multiple&&c.closest(chromeSelector)?c:null;};
 // Suppress the platform select popup before its default pointer action.
 for(const type of ['pointerdown','mousedown'])document.addEventListener(type,e=>{if(control(e)&&e.button===0)e.preventDefault();},true);
 document.addEventListener('click',e=>{const c=control(e);if(!c)return;e.preventDefault();e.stopImmediatePropagation();showChoice(c);},true);
 document.addEventListener('keydown',e=>{const c=control(e);if(c&&['Enter',' ','ArrowDown','ArrowUp','F4'].includes(e.key)){e.preventDefault();e.stopImmediatePropagation();showChoice(c);}},true);
}
// Shared geometry and interaction feedback. Scope to application chrome only;
// never install in chapter frames or style a book's HTML elements.
function installChrome(){if(root!==root.top||!document.head||document.getElementById('sh-unified-chrome'))return;
const style=document.createElement('style');style.id='sh-unified-chrome';style.textContent=`
:root{--sh-control-radius:8px;--sh-panel-radius:14px;--sh-touch:44px}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#selection-tools,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#modal-container.sh-reader-modal){font-family:system-ui,sans-serif;accent-color:var(--sh-reader-fg);-webkit-tap-highlight-color:transparent}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#modal-container.sh-reader-modal) :is(button,select,input:not([type=checkbox]):not([type=radio]):not([type=range]):not([type=color]),textarea){border-radius:var(--sh-control-radius);box-sizing:border-box;font-family:system-ui,sans-serif;min-height:var(--sh-touch);max-width:100%}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#modal-container.sh-reader-modal) :is(button,select,input,textarea):focus-visible{outline:2px solid var(--sh-reader-fg);outline-offset:-2px}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#selection-tools,#modal-container.sh-reader-modal) button:disabled{opacity:.4!important;cursor:default}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#selection-tools,#modal-container.sh-reader-modal) button:not(:disabled):active{background:var(--sh-reader-surface)!important;color:var(--sh-reader-fg)!important}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#modal-container.sh-reader-modal) button[aria-pressed=true]{background:var(--sh-reader-surface)!important;box-shadow:inset 0 0 0 1px var(--sh-reader-line)}
.sh-settings .sh-entry,.sh-secondary .sh-result,#search-panel .search-result{border-radius:0}
#selection-tools{border-radius:var(--sh-control-radius)!important;border-color:var(--sh-reader-line)!important}
#selection-actions button{border-radius:var(--sh-control-radius)!important}
.sh-settings .sh-head h2,.sh-secondary .sh-sec-head h2{font-size:17px;font-weight:600}
#search-run,#record-save,#summary-save,#format-save,#auto-save{background:var(--sh-reader-fg);color:var(--sh-reader-bg);border-color:var(--sh-reader-fg)}
#search-scope,#search-stop,#search-query,#records-panel textarea,#format-panel textarea{background:var(--sh-reader-field);border-color:var(--sh-reader-line);color:var(--sh-reader-fg)}

:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,.sh-image-chrome,#flow-image-viewer,#sh-ink-toolbar,.sh-ink-list,#flow-ink-toolbar,#selection-tools,#modal-container.sh-reader-modal) button{border:0!important;box-shadow:none;vertical-align:middle}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) button:not(.flow-icon):not(.color-dot){padding-inline:8px}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,#selection-tools) button svg{flex-shrink:0;vertical-align:middle}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) :is(select,input:not([type=checkbox]):not([type=radio]):not([type=range]):not([type=color]),textarea){border:1px solid var(--sh-reader-line);background-color:var(--sh-reader-field);color:var(--sh-reader-fg);padding:5px 8px}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input:is([type=checkbox],[type=radio]){appearance:none;vertical-align:middle;width:20px;height:20px;min-width:20px;border:1.5px solid var(--sh-reader-fg);background:transparent;margin:4px 8px 4px 0;border-radius:4px;display:inline-grid;place-content:center}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input[type=radio]{border-radius:50%}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input:is([type=checkbox],[type=radio]):checked::after{content:"";width:10px;height:10px;background:var(--sh-reader-fg);border-radius:2px}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input[type=radio]:checked::after{border-radius:50%}

.sh-choice-layer{position:fixed;inset:0;z-index:40;display:grid;place-items:center;padding:16px;background:#0005;color:var(--sh-reader-fg);font:15px/1.5 system-ui,sans-serif}
.sh-choice-layer section{width:min(100%,420px);max-height:calc(100dvh - 32px);display:flex;flex-direction:column;padding:16px;background:var(--sh-reader-bg);border-radius:14px;box-shadow:0 4px 24px #0003}
.sh-choice-layer strong{font-size:17px;margin-bottom:8px}.sh-choice-body{min-height:0;overflow-y:auto;overscroll-behavior:contain}.sh-choice-body button{display:block;width:100%;text-align:start;min-height:44px;border:0;background:transparent;padding:8px;color:inherit}.sh-choice-body button[aria-pressed=true]{background:var(--sh-reader-surface);font-weight:600}.sh-choice-body button:disabled{opacity:.4}
.sh-choice-footer{display:flex;justify-content:flex-end;gap:8px;margin-top:8px}.sh-choice-footer button{min-width:64px;min-height:44px;border:0;background:transparent;color:inherit}.sh-choice-footer button:last-child:not(:first-child){background:var(--sh-reader-surface)}
.sh-choice-channel{display:grid;grid-template-columns:26px 1fr;align-items:center;gap:6px}.sh-choice-channel input[type=range]{appearance:none;height:44px;min-height:44px;background:transparent;padding:0;border:0}.sh-choice-channel input[type=range]::-webkit-slider-runnable-track{height:3px;background:var(--sh-reader-line);border-radius:2px}.sh-choice-channel input[type=range]::-webkit-slider-thumb{appearance:none;width:18px;height:18px;margin-top:-7.5px;border-radius:50%;background:var(--sh-reader-fg)}
.sh-choice-color{height:56px;border:1px solid var(--sh-reader-line);border-radius:8px;margin-bottom:8px}.sh-choice-body input{box-sizing:border-box;width:100%;min-height:44px;border:1px solid var(--sh-reader-line);border-radius:8px;color:inherit;background:var(--sh-reader-field);padding:8px}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,.sh-reader-overlay,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel,#flow-ink-toolbar) select{appearance:none;padding-inline-end:26px;background-image:linear-gradient(45deg,transparent 50%,currentColor 50%),linear-gradient(135deg,currentColor 50%,transparent 50%);background-position:calc(100% - 14px) 50%,calc(100% - 10px) 50%;background-size:4px 4px;background-repeat:no-repeat}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input[type=range]{appearance:none;height:44px;background:transparent;vertical-align:middle}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input[type=range]::-webkit-slider-runnable-track{height:3px;border-radius:2px;background:var(--sh-reader-line)}
:is(.sh-mobile-main,.sh-mobile-format,.sh-settings,.sh-secondary,#reader-menu,.reader-secondary,#records-panel,#search-panel,#format-panel,#auto-panel) input[type=range]::-webkit-slider-thumb{appearance:none;width:18px;height:18px;border-radius:50%;background:var(--sh-reader-fg);margin-top:-7.5px}
`;document.head.append(style);bindChoices();}
function nativeRoute(path){const p=root.portReaderPalette;return p?path+'?bg='+encodeURIComponent(p.bg)+'&fg='+encodeURIComponent(p.fg):path;}
function apply(s){installChrome();const p=palette(s),r=document.documentElement.style;const vars={bg:p.bg,fg:p.fg,muted:p.muted,line:p.line,field:p.field,surface:p.surface,accent:p.fg};for(const [k,v] of Object.entries(vars))r.setProperty('--sh-reader-'+k,v);r.setProperty('--sh-reader-mode',p.dark?'dark':'light');r.colorScheme=p.dark?'dark':'light';
  const legacy={'window-background':p.bg,'window-background2':p.surface,'window-foreground':p.fg,'window-hover-foreground':p.link,'link-foreground':p.link,'faded-text':p.muted,'bar-background':p.surface,'bar-foreground':p.fg,'list-hover-background':p.surface,'list-hover-foreground':p.fg,'tree-highlight-item':p.surface,'button-start':p.fg,'button-end':p.fg,'button-text':p.bg,'dialog-background':p.bg,'dialog-background-image':'none','dialog-foreground':p.fg,'input-background':p.field,'input-foreground':p.fg,'input-focus-outline-color':p.fg};for(const [k,v] of Object.entries(legacy))r.setProperty('--calibre-color-'+k,v);root.portReaderPalette=p;return p;
}
root.PortReaderPalette={palette,apply,nativeRoute,closeChoice};
})(typeof window==='undefined'?globalThis:window);
