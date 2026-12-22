// Run from the mobile repo after installing both web project workspaces.
const path=require('node:path'), fs=require('node:fs');
const root=path.resolve(process.argv[2]||'../ilmAI','projects');
const plants=path.join(root,'plants-project');
const space=path.join(root,'space-mission');
const esbuild=require(path.join(plants,'node_modules/esbuild'));
const labs=path.join(plants,'src/features/life-zoom/simulation/labs');
const modules=path.join(space,'src/modules');
const out=path.resolve('app/src/main/assets');
async function run(){
  const dirs=fs.readdirSync(modules).filter(d=>fs.existsSync(path.join(modules,d,'codex.ts')));
  const imports=dirs.map(d=>'require("./'+d+'/codex.ts")').join(',');
  const source='module.exports={base:require("./codex/entries.ts"),craft:require("./craft/crafts.ts"),position:require("./craft/position.ts"),modules:['+imports+'],journeys:require("./journeys/index.ts").default,model:require('+JSON.stringify(labs+'/labscience.ts')+'),viva:require('+JSON.stringify(labs+'/viva.ts')+')}';
  const result=await esbuild.build({stdin:{contents:source,resolveDir:modules},bundle:true,write:false,platform:'node',
    alias:{'@':path.join(space,'src')},plugins:[{name:'data-only',setup(build){
      build.onResolve({filter:/components\//},args=>({namespace:'ui',path:args.path}));
      build.onLoad({filter:/.*/,namespace:'ui'},()=>({contents:'module.exports={};'}));
    }}]});
  const data={};
  new Function('module','require',result.outputFiles[0].text)(data,require);
  const {modules:defs,journeys,model:m,viva}=data.exports;
  const codex=[...defs.flatMap(d=>Object.entries(d).filter(([k])=>k.endsWith('CODEX')).flatMap(([,v])=>v)),...journeys.codex];
  const {base,craft,position}=data.exports;
  const atlas=craft.CRAFTS.map(c=>{
    const item={title:c.name,aliases:c.aliases,category:"Spacecraft",id:c.id,agency:c.agency,
      launch:c.launch,status:c.status,body:c.goal,facts:[c.result,c.fact],path:c.path,
      location:position.describePlace(c,Date.parse("2026-11-30T00:00:00Z"))};
    if(c.place.t==="escape"){
      item.escape=c.place;
      // The web simulation interpolates between encounter dates before escape.
      item.track=[...c.path.map(w=>w[0]),c.place.ep].map(date=>{
        const t=Date.parse(date+"T12:00:00Z");
        const {x,y,z}=position.craftPos(c,t,{});
        return [Math.floor(t/86400000),x,y,z];
      });
    }
    return item;
  });
  const extra=base.CODEX_ENTRIES.filter(e=>!codex.some(x=>x.id===e.id));
  console.log("Spacecraft",atlas.length,"additional topics",extra.length);
  fs.writeFileSync(path.join(out,"atlas.json"),JSON.stringify({asOf:craft.DATA_AS_OF,items:[...atlas,...extra]}));
  const curves=Object.entries(m.LIM_LEVELS).map(([key,levels])=>{
    const relax=m.LIM_RELAX[key];
    const fixed={...m.LIM_RUN1,[relax.key]:relax.to};
    return {key,relax:relax.key+' = '+relax.to,levels,base:levels.map(x=>m.limRate(key,x,m.LIM_RUN1)),changed:levels.map(x=>m.limRate(key,x,fixed))};
  });
  const plant={curves,counts:m.engCounts(),pigments:m.PIGMENTS,distances:m.ING_DISTANCES.map(d=>[d,m.ingBubbles(d,false),m.ingBubbles(d,true)]),
    viva:['ING','SACHS','ENG','CHR','LIM'].map(id=>viva['VIVA_'+id])};
  console.log(codex.length,plant.viva.map(v=>v.length));
  for(const [name,value] of Object.entries({codex,plant}))fs.writeFileSync(path.join(out,name+'.json'),JSON.stringify(value));
}
run().catch(e=>{console.error(e.message);process.exitCode=1});
