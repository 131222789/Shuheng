/* Stage 7.5.3: compact selection color controls, using Calibre's existing styles. */
(function(root){
  'use strict';
  const colors=[['yellow','黄色'],['green','绿色'],['blue','蓝色'],['red','粉色'],['purple','紫色']];
  function control(name, shade, selected, action, back=false){
    const b=document.createElement('span');
    b.setAttribute('role','button'); b.setAttribute('aria-label',name);b.title=name;b.tabIndex=0;
    b.style.cssText='display:inline-flex;align-items:center;justify-content:center;box-sizing:border-box;width:38px;height:38px;flex:0 0 38px;cursor:pointer;touch-action:manipulation;user-select:none;';
    const dot=document.createElement('span');
    dot.style.cssText='display:block;box-sizing:border-box;width:20px;height:20px;border-radius:50%;border:1px solid currentColor;pointer-events:none;';
    if(back){dot.style.cssText='font:22px sans-serif;pointer-events:none;';dot.textContent='‹';}
    else {dot.style.backgroundColor=shade; if(selected){dot.style.outline='2px solid currentColor';dot.style.outlineOffset='2px';}}
    b.append(dot);
    const invoke=e=>{e.preventDefault();e.stopPropagation();action();};
    b.addEventListener('mousedown',e=>e.preventDefault());
    b.addEventListener('click',invoke);
    b.addEventListener('keydown',e=>{if(e.key==='Enter'||e.key===' ')invoke(e);});
    b.addEventListener('contextmenu',e=>{e.preventDefault();e.stopPropagation();});
    return b;
  }
  function render(row,{makeStyle,dark,current,choose,back}){
    row.replaceChildren();
    for(const [which,label] of colors){
      const style=makeStyle({type:'builtin',kind:'color',which});
      row.append(control(label,style.highlight_shade(dark),style.key===current.key,()=>choose(style)));
    }
    row.append(control('返回选区工具栏','',false,back,true));
  }
  root.PortHighlightPalette={control,render};
})(window);
