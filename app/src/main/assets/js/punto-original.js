/* RENPA 3.7. Point analysis uses native ETRS89 / UTM 30N polygon vertices,
   preserving float64 coordinates. The map renderer remains independent. */
(function(root){
 'use strict';
 const a=6378137,f=1/298.257222101,n=f/(2-f),e=Math.sqrt(f*(2-f)),k0=0.9996;
 const n2=n*n,n3=n2*n,n4=n3*n,n5=n4*n,n6=n5*n;
 const A=a/(1+n)*(1+n2/4+n4/64+n6/256);
 const alpha=[
  n/2-2*n2/3+5*n3/16+41*n4/180-127*n5/288+7891*n6/37800,
  13*n2/48-3*n3/5+557*n4/1440+281*n5/630-1983433*n6/1935360,
  61*n3/240-103*n4/140+15061*n5/26880+167603*n6/181440,
  49561*n4/161280-179*n5/168+6601661*n6/7257600,
  34729*n5/80640-3418889*n6/1995840,
  212378941*n6/319334400
 ];
 function project(lon,lat){
  const t=Math.tan(lat*Math.PI/180),l=(lon+3)*Math.PI/180;
  const tp=Math.sinh(Math.asinh(t)-e*Math.atanh(e*t/Math.hypot(1,t)));
  const xi=Math.atan2(tp,Math.cos(l)),eta=Math.asinh(Math.sin(l)/Math.hypot(tp,Math.cos(l)));
  let x=eta,y=xi;
  for(let j=1;j<=alpha.length;j++){
   x+=alpha[j-1]*Math.cos(2*j*xi)*Math.sinh(2*j*eta);
   y+=alpha[j-1]*Math.sin(2*j*xi)*Math.cosh(2*j*eta);
  }
  return [500000+k0*A*x,k0*A*y];
 }
 // 0=outside, 1=inside, 2=on boundary; include hole boundaries as polygon boundaries.
 const eps=0.000001;
 function ring(d,offset,count,x,y){
  let inside=false;
  for(let i=0,j=count-1;i<count;j=i++){
   const ax=d[offset+2*j],ay=d[offset+2*j+1],bx=d[offset+2*i],by=d[offset+2*i+1];
   if(x>=Math.min(ax,bx)-eps&&x<=Math.max(ax,bx)+eps&&y>=Math.min(ay,by)-eps&&y<=Math.max(ay,by)+eps){
    const dx=bx-ax,dy=by-ay,len=Math.hypot(dx,dy);
    if(len?Math.abs((x-ax)*dy-(y-ay)*dx)<=eps*len:Math.hypot(x-ax,y-ay)<=eps)return 2;
   }
   if((ay>y)!==(by>y)&&x<ax+(bx-ax)*(y-ay)/(by-ay))inside=!inside;
  }
  return inside?1:0;
 }
 function create(index,buffer){
  if(index.version!==37||index.crs!=='EPSG:25830'||buffer.byteLength!==index.bytes||!Array.isArray(index.keys)||!Array.isArray(index.polygons))throw Error('Cartografía de punto incompatible o incompleta');
  let d;
  if(new Uint8Array(new Uint16Array([1]).buffer)[0]===1)d=new Float64Array(buffer);
  else{const v=new DataView(buffer);d=new Float64Array(buffer.byteLength/8);for(let i=0;i<d.length;i++)d[i]=v.getFloat64(i*8,true);}
  function hitIndices(lon,lat){
   if(!Number.isFinite(lon)||!Number.isFinite(lat))throw Error('Coordenadas no válidas');
   // Conservative geographic envelope for the four Andalusian source layers, including marine areas.
   if(lon< -10||lon>1||lat<33||lat>41)return [];
   const [x,y]=project(lon,lat),hits=new Set();
   for(const [id,minx,miny,maxx,maxy,start,lengths] of index.polygons){
    if(hits.has(id)||x<minx-eps||x>maxx+eps||y<miny-eps||y>maxy+eps)continue;
    const exterior=ring(d,start,lengths[0],x,y);
    if(!exterior)continue;
    if(exterior===2){hits.add(id);continue;}
    let offset=start+lengths[0]*2,excluded=false;
    for(let i=1;i<lengths.length;i++){
     const h=ring(d,offset,lengths[i],x,y);offset+=lengths[i]*2;
     if(h===1){excluded=true;break;}
    }
    if(!excluded)hits.add(id);
   }
   return [...hits].sort((a,b)=>a-b);
  }
  return {hitIndices,query:(lon,lat)=>hitIndices(lon,lat).map(i=>index.keys[i])};
 }
 let loading;
 function load(){
  if(!loading){
   loading=(async()=>{
    const i=await fetch('data/punto-indice.json?v=20261214T145131Z');if(!i.ok)throw Error('Índice cartográfico no disponible');const index=await i.json();
    const parts=index.parts||['punto-original.bin'];if(!Array.isArray(parts)||parts.some(p=>!/^punto-original(?:-\d{3})?\.bin$/.test(p)))throw Error('Índice de archivos incompatible');
    const buffers=await Promise.all(parts.map(async p=>{const r=await fetch('data/'+p+'?v=20261214T145131Z');if(!r.ok)throw Error('Cartografía de punto incompleta');return new Uint8Array(await r.arrayBuffer());}));
    const bytes=buffers.reduce((a,b)=>a+b.length,0);if(bytes!==index.bytes)throw Error('Cartografía de punto incompatible');const result=new Uint8Array(bytes);let offset=0;for(const b of buffers){result.set(b,offset);offset+=b.length;}return create(index,result.buffer);
   })().catch(err=>{loading=null;throw err;});
  }
  return loading;
 }
 root.RENPA_PUNTO_ORIGINAL={create,project,load};
})(typeof window!=='undefined'?window:globalThis);
