(function(){
if(window.__wsgR)return;window.__wsgR=true;window.__wsgVer='3';

// ========== 单高亮框（不再全量打框，性能优化） ==========
var H=document.createElement('div');
H.id='__wsgH';
H.style.cssText='position:fixed;pointer-events:none;z-index:2147483645;border:2px solid #2563EB;background:rgba(37,99,235,0.12);display:none;border-radius:2px;box-sizing:border-box;box-shadow:0 0 0 1px rgba(37,99,235,0.3);';
document.body.appendChild(H);

var LB=document.createElement('div');
LB.id='__wsgLB';
LB.style.cssText='position:fixed;pointer-events:none;z-index:2147483647;display:none;font:11px/18px sans-serif;font-weight:bold;color:#fff;background:#2563EB;padding:0 6px;border-radius:3px;white-space:nowrap;box-shadow:0 1px 3px rgba(0,0,0,0.3);';
document.body.appendChild(LB);

window.__wsgTarget=null;
window.__wsgEditMode=false;
window.__wsgLocked=false; // 抽屉打开时锁住选择，点击空白不选中元素

// ========== CSS.escape polyfill ==========
if(!window.CSS||!CSS.escape){
var esc={escape:function(v){return String(v).replace(/([!"#$%&'()*+,./:;<=>?@[\\\]^`{|}~])/g,'\\$1');}};
if(!window.CSS)window.CSS=esc;else window.CSS.escape=esc.escape;
}

// ========== 生成唯一 CSS 选择器 ==========
function gU(el){
try{
if(!el||el===document.body||el===document.documentElement)return'html>body';
if(el.id)return'#'+CSS.escape(el.id);
var p=[],c=el;
while(c&&c!==document.body&&c!==document.documentElement){
var t=c.tagName.toLowerCase(),pa=c.parentElement;
if(pa){
var s=Array.from(pa.children).filter(function(x){return x.tagName===c.tagName;});
var idx=s.indexOf(c);
if(idx>=0)t+=':nth-of-type('+(idx+1)+')';
}
p.unshift(t);c=pa;
}
return p.join(' > ');
}catch(e){return'html>body';}
}

function gUVerified(el){
var sel=gU(el);
try{
var found=document.querySelectorAll(sel);
if(found.length===1&&found[0]===el)return sel;
var all=document.querySelectorAll('body *');
for(var i=0;i<all.length;i++){
if(all[i]===el)return'body > *:nth-of-type('+(i+1)+')';
}
return sel;
}catch(e){return sel;}
}

// ========== 元素信息 ==========
function gI(el){
try{
if(!el)return null;
var tag=el.tagName.toLowerCase();
var attr=function(n){try{return el.getAttribute(n)||'';}catch(e){return '';}};
var isForm=(tag==='input'||tag==='textarea'||tag==='select');
return{
tag:tag,
id:el.id||'',
sel:gUVerified(el),
txt:(el.textContent||'').trim().substring(0,120),
hasChild:!!(el.children&&el.children.length>0),
hasParent:!!(el.parentElement&&el.parentElement!==document.body&&el.parentElement!==document.documentElement),
hasNext:!!(el.nextElementSibling),
hasPrev:!!(el.previousElementSibling),
// 可视化编辑：当前元素的内容与属性，供原生面板的编辑框回填
text:(el.textContent||'').substring(0,8000),
html:((tag==='html')?'':(el.innerHTML||'')).substring(0,8000),
href:attr('href'),
src:attr('src'),
alt:attr('alt'),
onclick:attr('onclick'),
value:isForm?(el.value||''):'',
checked:!!el.checked,
inputType:tag==='input'?(attr('type')||'text').toLowerCase():''
};
}catch(e){return null;}
}

// ========== 读取元素当前计算样式 ==========
function gS(el){
try{
var st=getComputedStyle(el);
return{
backgroundColor:st.backgroundColor,
color:st.color,
fontSize:st.fontSize,
fontWeight:st.fontWeight,
textAlign:st.textAlign,
padding:st.padding,
margin:st.margin,
borderRadius:st.borderRadius,
width:st.width,
height:st.height,
display:st.display,
position:st.position,
zIndex:st.zIndex,
opacity:st.opacity,
border:st.border,
boxShadow:st.boxShadow,
lineHeight:st.lineHeight,
letterSpacing:st.letterSpacing,
transform:st.transform
};
}catch(e){return null;}
}

function getBoxRect(el){
try{
var r=el.getBoundingClientRect();
if(!r||r.width<2||r.height<2)return null;
return{top:r.top,left:r.left,width:r.width,height:r.height};
}catch(e){return null;}
}

// ========== 定位高亮框到元素 ==========
function placeHighlight(el){
var r=getBoxRect(el);
if(!r){hideHighlight();return;}
H.style.display='block';
H.style.top=r.top+'px';
H.style.left=r.left+'px';
H.style.width=r.width+'px';
H.style.height=r.height+'px';
LB.style.display='block';
LB.textContent=el.tagName.toLowerCase();
var lt=r.left;
var ltop=r.top-22;
if(ltop<0)ltop=r.top+r.height+2;
LB.style.left=lt+'px';
LB.style.top=ltop+'px';
}

function hideHighlight(){
H.style.display='none';
LB.style.display='none';
}

// ============================================================
// ========== 交互层（v3） ==========
// 旧实现的两个问题：
//   1) 只 preventDefault 不 stopImmediatePropagation。preventDefault 只取消
//      “浏览器默认动作”（跳转/提交/勾选），取消不了网页自己注册的监听器，
//      所以用 touchstart/touchend/pointerdown 自己实现 tap 的页面（Zepto tap、
//      fastclick、Swiper、Hammer、播放器）照样响应；
//   2) touchstart 上 preventDefault 会连带禁掉页面原生滚动。
// 现在：监听全部挂 window 捕获阶段（事件链最外层），同一处理器里“先取值、再拦截”；
//      拦截用 stopImmediatePropagation()，不 cancel touchstart/touchmove，滚动保留。
// ============================================================

var lastHoverEl=null;
var lastSelTime=0;
var NON_SELECTABLE={'__wsgH':1,'__wsgLB':1};

// 覆盖层元素 -> 被覆盖的 iframe
function unwrap(el){
if(!el)return null;
if(el.__wsgCoverFor)return el.__wsgCoverFor;
return el;
}

function hoverAt(x,y){
var el=unwrap(document.elementFromPoint(x,y));
if(!el||NON_SELECTABLE[el.id])return;
if(el===lastHoverEl)return;
lastHoverEl=el;
placeHighlight(el);
}

function selectAt(x,y){
var el=unwrap(document.elementFromPoint(x,y));
if(!el||NON_SELECTABLE[el.id])return;
var now=Date.now();
// 同一次物理点击会先后产生 touchend 与（合成）click，同一元素 700ms 内只上报一次。
// 注意：这个去重只作用于“上报”，不参与拦截——拦截在 onGuard 里无条件先执行，
// 所以不会再出现旧版“去重 return 把 click 放给网页”的漏洞。
if(el===window.__wsgTarget&&now-lastSelTime<700)return;
lastSelTime=now;
window.__wsgTarget=el;
lastHoverEl=el;
placeHighlight(el);
var info=gI(el);
if(info)Android.onBoxClicked(JSON.stringify(info));
}

// 需要拦截的事件（全部在 window 捕获阶段）
var GUARD_TYPES=[
'pointerdown','pointerup','mousedown','mouseup',
'touchstart','touchend',
'click','dblclick','auxclick',
'contextmenu','submit','dragstart','selectstart',
'mouseover','mousemove'
];

// 需要取消默认动作的事件（其余只断传播，避免连带影响滚动/焦点）
var DEFAULT_TYPES={'click':1,'dblclick':1,'auxclick':1,'contextmenu':1,'submit':1,'dragstart':1};

function onGuard(e){
if(!window.__wsgEditMode)return;
var t=e.type;

// 调试（选择元素）状态下，任何交互事件都必须拦住，绝不透传给网页。
// 注意：__wsgLocked 只表示“抽屉打开，不上报新的选中项”，不等于放行！
// 一次物理点击的顺序是 touchend -> 原生打开抽屉(__wsgLockSelect(true)) -> 合成 click；
// 如果 locked 时直接 return，合成 click 就会落到 <a> 上触发链接跳转（穿透点击）。
if(window.__wsgLocked){
e.stopImmediatePropagation();
if(DEFAULT_TYPES[t])e.preventDefault();
return;
}

if(t==='mouseover'||t==='mousemove'){
hoverAt(e.clientX,e.clientY);
e.stopImmediatePropagation();
return;
}

if(t==='touchend'||t==='click'){
if(t==='click'){
// 键盘触发的 click（detail===0 且无坐标）不参与选择
if(!(e.detail===0&&e.clientX===0&&e.clientY===0))selectAt(e.clientX,e.clientY);
}else{
var ct=e.changedTouches&&e.changedTouches[0];
if(ct)selectAt(ct.clientX,ct.clientY);
}
}

e.stopImmediatePropagation();
if(DEFAULT_TYPES[t])e.preventDefault();
}

// ========== iframe 覆盖层 ==========
// 跨域 iframe 内部的事件只在它自己的 document 里派发，顶层 window 根本收不到，
// 事件层拦不住（点一下就跳转/播放）。这里在 iframe 上方盖一层透明 div：
// 点击落在 div 上 -> window 捕获先接住 -> elementFromPoint 命中 div -> 映射回 iframe。
// 只覆盖 iframe，不做全屏覆盖，所以页面内部滚动容器不受影响。
var coverList=[];
var coverTimer=null;
var coverPending=false;

function hideCovers(){
for(var i=0;i<coverList.length;i++){try{coverList[i].box.style.display='none';}catch(e){}}
}

function clearCovers(){
for(var i=0;i<coverList.length;i++){
try{if(coverList[i].box.parentNode)coverList[i].box.parentNode.removeChild(coverList[i].box);}catch(e){}
try{coverList[i].el.__wsgCover=null;}catch(e){}
}
coverList=[];
}

function syncCovers(){
if(coverPending)return;
coverPending=true;
var raf=window.requestAnimationFrame||function(f){return setTimeout(f,16);};
raf(function(){coverPending=false;doSyncCovers();});
}

function doSyncCovers(){
if(!window.__wsgEditMode||window.__wsgLocked){hideCovers();return;}
var frames;
try{frames=document.querySelectorAll('iframe,frame');}catch(e){return;}

// 清理已经不在文档里的
for(var i=coverList.length-1;i>=0;i--){
var dead=false;
try{dead=!document.contains(coverList[i].el);}catch(e){dead=true;}
if(dead){try{if(coverList[i].box.parentNode)coverList[i].box.parentNode.removeChild(coverList[i].box);}catch(e){}coverList.splice(i,1);}
}

// 新建缺失的
for(var k=0;k<frames.length;k++){
var f=frames[k];
if(f.__wsgCover&&f.__wsgCover.parentNode)continue;
var d=document.createElement('div');
d.setAttribute('data-wsg-cover','1');
d.__wsgCoverFor=f;
d.style.cssText='position:fixed;display:block;pointer-events:auto;background:transparent;z-index:2147483646;';
try{document.body.appendChild(d);}catch(e){continue;}
f.__wsgCover=d;
coverList.push({el:f,box:d});
}

// 跟随位置
for(var m=0;m<coverList.length;m++){
var c=coverList[m],r=null;
try{r=c.el.getBoundingClientRect();}catch(e){r=null;}
if(!r||r.width<1||r.height<1||r.bottom<=0||r.top>=window.innerHeight||r.right<=0||r.left>=window.innerWidth){
c.box.style.display='none';continue;
}
c.box.style.display='block';
c.box.style.top=r.top+'px';
c.box.style.left=r.left+'px';
c.box.style.width=r.width+'px';
c.box.style.height=r.height+'px';
}
}

function onScroll(){
if(!window.__wsgEditMode)return;
if(lastHoverEl){placeHighlight(lastHoverEl);}
syncCovers();
}

// ========== 注册（window 捕获阶段，事件链最外层） ==========
var optActive={capture:true,passive:false};
for(var gi=0;gi<GUARD_TYPES.length;gi++){
window.addEventListener(GUARD_TYPES[gi],onGuard,optActive);
}
window.addEventListener('scroll',onScroll,true);
window.addEventListener('resize',function(){if(window.__wsgEditMode)syncCovers();},true);
window.addEventListener('orientationchange',function(){if(window.__wsgEditMode)syncCovers();},true);

// ========== 导航函数 ==========
function navTo(fn){
try{
var el=window.__wsgTarget;
if(!el){Android.onNavResult(null);return;}
var next=fn(el);
if(!next){Android.onNavResult(null);return;}
window.__wsgTarget=next;
lastHoverEl=next;
placeHighlight(next);
var info=gI(next);
Android.onNavResult(info?JSON.stringify(info):null);
}catch(e){Android.onError('nav:'+e);}
}

window.__wsgNavParent=function(){navTo(function(el){return (el.parentElement&&el.parentElement!==document.body&&el.parentElement!==document.documentElement)?el.parentElement:null;});};
window.__wsgNavChild=function(){navTo(function(el){return el.firstElementChild||null;});};
window.__wsgNavNext=function(){navTo(function(el){return el.nextElementSibling||null;});};
window.__wsgNavPrev=function(){navTo(function(el){return el.previousElementSibling||null;});};

// ========== 刷新当前选中元素信息 ==========
window.__wsgGetCurrent=function(){
var el=window.__wsgTarget;
if(!el)return null;
var info=gI(el);
info.style=gS(el);
return JSON.stringify(info);
};

// ========== 开关编辑模式 ==========
window.__wsgToggle=function(e){
window.__wsgEditMode=!!e;
if(!e){
hideHighlight();
window.__wsgTarget=null;
lastHoverEl=null;
window.__wsgLocked=false;
clearCovers();
if(coverTimer){clearInterval(coverTimer);coverTimer=null;}
}else{
// 开启时先把已有 iframe 盖上，再默认选中根元素（html），给用户明确反馈
syncCovers();
if(!coverTimer){
coverTimer=setInterval(function(){
if(window.__wsgEditMode&&!window.__wsgLocked)doSyncCovers();
},1000);
}
var root=document.documentElement;
window.__wsgTarget=root;
lastHoverEl=root;
placeHighlight(root);
var info=gI(root);
if(info)Android.onBoxClicked(JSON.stringify(info));
}
};

// ========== 锁定/解锁选择（抽屉打开时锁住） ==========
window.__wsgLockSelect=function(lock){
window.__wsgLocked=!!lock;
if(lock)hideCovers();else syncCovers();
};

// ========== 编辑引擎 ==========
window.__wsgEdit={};

var PROPS={
setBackgroundColor:'backgroundColor',
setTextColor:'color',
setFontSize:'fontSize',
setFontWeight:'fontWeight',
setTextAlign:'textAlign',
setPadding:'padding',
setMargin:'margin',
setBorderRadius:'borderRadius',
setWidth:'width',
setHeight:'height',
setDisplay:'display',
setPosition:'position',
setZIndex:'zIndex',
setOpacity:'opacity',
setBorder:'border',
setBoxShadow:'boxShadow',
setLineHeight:'lineHeight',
setLetterSpacing:'letterSpacing',
setTransform:'transform'
};

Object.keys(PROPS).forEach(function(k){
window.__wsgEdit[k]=function(sel,val){
try{
var el=document.querySelector(sel);
if(!el)return 'FAIL:元素不存在 '+sel;
el.style[PROPS[k]]=val;
return 'OK';
}catch(e){return 'FAIL:'+e.message;}
};
});

window.__wsgEdit.setText=function(sel,val){
try{
var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;
el.textContent=val;
return 'OK';
}catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.setHTML=function(sel,val){
try{var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;el.innerHTML=val;return 'OK';}
catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.setHref=function(sel,val){
try{var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;el.href=val;return 'OK';}
catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.setSrc=function(sel,val){
try{var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;el.src=val;return 'OK';}
catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.setAlt=function(sel,val){
try{var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;el.alt=val;return 'OK';}
catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.setValue=function(sel,val){
try{
var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;
el.value=val;
try{el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}
return 'OK';
}catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.setChecked=function(sel,val){
try{
var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;
el.checked=(val===true||val==='true'||val==='1');
try{el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}
return 'OK';
}catch(e){return 'FAIL:'+e.message;}
};

// 点击事件：直接写 onclick 属性（编辑模式下点击被拦截，退出选择模式后生效）
window.__wsgEdit.setOnClick=function(sel,val){
try{
var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;
if(val)el.setAttribute('onclick',val);else el.removeAttribute('onclick');
return 'OK';
}catch(e){return 'FAIL:'+e.message;}
};

function insertHTML(sel,val,pos){
try{
var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;
if(!val)return 'FAIL:插入内容为空';
el.insertAdjacentHTML(pos,val);
return 'OK';
}catch(e){return 'FAIL:'+e.message;}
}

// 插入 HTML：元素上方 / 下方 / 内部开头 / 内部末尾
window.__wsgEdit.insertAbove=function(sel,val){return insertHTML(sel,val,'beforebegin');};
window.__wsgEdit.insertBelow=function(sel,val){return insertHTML(sel,val,'afterend');};
window.__wsgEdit.insertInnerTop=function(sel,val){return insertHTML(sel,val,'afterbegin');};
window.__wsgEdit.insertInnerBottom=function(sel,val){return insertHTML(sel,val,'beforeend');};

window.__wsgEdit.hide=function(sel){
try{var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;el.style.display='none';return 'OK';}
catch(e){return 'FAIL:'+e.message;}
};

window.__wsgEdit.remove=function(sel){
try{var el=document.querySelector(sel);if(!el)return 'FAIL:元素不存在 '+sel;el.remove();return 'OK';}
catch(e){return 'FAIL:'+e.message;}
};

// ========== 录制 ==========
window.__wsgRecorded=[];

// ========== 应用编辑（不自动重建，轻量） ==========
window.__wsgApplyEdit=function(method,selector,value){
try{
window.__wsgRecorded.push({selector:selector,method:method,value:value});
var fn=window.__wsgEdit[method];
if(!fn)return 'FAIL:未知方法 '+method;
return fn(selector,value);
}catch(e){return 'FAIL:'+e.message;}
};

// ========== 生成独立脚本 ==========
window.__wsgGenerateStandalone=function(){
var edits=window.__wsgRecorded;
if(!edits||edits.length===0)return '// 无编辑操作';

var propsKeys=Object.keys(PROPS);
var propsStr='var PROPS={'+propsKeys.map(function(k){
return k+':"'+PROPS[k]+'"';
}).join(',')+'};';

var code='var EDIT={};'+
'Object.keys(PROPS).forEach(function(k){EDIT[k]=function(sel,val){'+
'var el=document.querySelector(sel);if(!el)return;el.style[PROPS[k]]=val;};});'+
'EDIT.setText=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.textContent=val;};'+
'EDIT.setHTML=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.innerHTML=val;};'+
'EDIT.setHref=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.href=val;};'+
'EDIT.setSrc=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.src=val;};'+
'EDIT.setAlt=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.alt=val;};'+
'EDIT.setValue=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.value=val;};'+
'EDIT.setChecked=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.checked=(val===true||val==="true"||val==="1");};'+
'EDIT.setOnClick=function(sel,val){var el=document.querySelector(sel);if(!el)return;if(val)el.setAttribute("onclick",val);else el.removeAttribute("onclick");};'+
'EDIT.insertAbove=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.insertAdjacentHTML("beforebegin",val);};'+
'EDIT.insertBelow=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.insertAdjacentHTML("afterend",val);};'+
'EDIT.insertInnerTop=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.insertAdjacentHTML("afterbegin",val);};'+
'EDIT.insertInnerBottom=function(sel,val){var el=document.querySelector(sel);if(!el)return;el.insertAdjacentHTML("beforeend",val);};'+
'EDIT.hide=function(sel){var el=document.querySelector(sel);if(!el)return;el.style.display="none";};'+
'EDIT.remove=function(sel){var el=document.querySelector(sel);if(!el)return;el.remove();};';

var actions=edits.map(function(e){
return 'EDIT.'+e.method+'('+JSON.stringify(e.selector)+', '+JSON.stringify(e.value)+');';
}).join('\n  ');

return [
'// ===== Generated by WebScript Generator =====',
'// Steps: '+edits.length,
'// Paste into browser console and run.',
'',
'(function(){',
propsStr,
code,
'',
'  '+actions,
'})();'
].join('\n');
};

})();
