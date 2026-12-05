import { View, div } from "gpui-kit";
import { v_flex, h_flex, TextView } from "gpui-base";
import { theme, props, checking, readTextFile, writeTextFile, exec, notify } from "herdr";
const sections = ["Outstanding", "Recommendations", "README", "Changelog", "QA"];
const sample = {project:"Jarvis Translate", goal:"Verify the complete read-only app",baseline:"QA",verified:["Emulator model test"],outstanding:[{id:"JT-TEST",priority:"P0",state:"Blocked",title:"Connected acceptance",next:"Independent device evidence required"}],recommendations:[{id:"JT-RTEST",revision:1,priority:"P1",title:"Improve model selection",reason:"Test accuracy first"}]};
const parse = (s) => JSON.parse(s.replace(/^\uFEFF/, ""));
export default class ProjectPanel extends View {
  init(_props,cx) {
    this.folder=props()?.folder||"";this.tab="Outstanding";this.board=checking()?sample:null;this.docs={};this.decisions={};this.audit=null;this.error="";this.busy=false;this.loading=false;this.auditBusy=false;
    if(checking())return;
    this.reload(cx);cx.timer.every(30000,(cx)=>this.reload(cx));cx.timer.every(900000,(cx)=>this.runAudit(cx,true));
  }
  path(name){return this.folder.replace(/[\\/]$/, "")+"/"+name;}
  reload(cx){
    if(this.loading||this.busy||checking())return;this.loading=true;
    cx.spawn(async(cx)=>{try{
      if(!this.folder)throw new Error("Missing project folder");
      const board=await readTextFile(this.path("docs/project-board.json"));if(!board)throw new Error("Project board not found");
      this.board=parse(board);
      const raw=await readTextFile(this.path(".project-decisions.json"));this.decisions=raw?parse(raw).decisions||{}:{};
      const audit=await readTextFile(this.path(".project-audit.json"));this.audit=audit?parse(audit):null;
      this.docs={README:await readTextFile(this.path("README.md")),Changelog:await readTextFile(this.path("CHANGELOG.md"))};this.error="";
    }catch(e){this.error=String(e).slice(0,220);}finally{this.loading=false;cx.notify();}});
  }
  decide(item,decision,cx){
    if(this.busy||checking()||!this.folder)return;this.busy=true;cx.notify();
    cx.spawn(async(cx)=>{try{
      const path=this.path(".project-decisions.json");const before=await readTextFile(path);const data=before?parse(before):{schema:1,decisions:{}};data.decisions=data.decisions||{};
      data.decisions[item.id]={decision,revision:item.revision,recorded_at:new Date().toISOString()};await writeTextFile(path,JSON.stringify(data,null,2)+"\n",before);
      const after=parse(await readTextFile(path));if(after.decisions[item.id]?.decision!==decision||after.decisions[item.id]?.revision!==item.revision)throw new Error("Decision readback failed");
      this.decisions=after.decisions;this.error="";notify({title:"Project decision saved",body:item.id+": "+decision});
    }catch(e){this.error=String(e).slice(0,220);}finally{this.busy=false;cx.notify();}});
  }
  runAudit(cx,automatic=false){
    if(this.auditBusy||checking()||!this.folder)return;this.auditBusy=true;cx.notify();
    cx.spawn(async(cx)=>{try{const before=await readTextFile(this.path(".project-audit.json"));await exec("python",["scripts/project_audit.py","--record"],{cwd:this.folder,timeout:60000});const raw=await readTextFile(this.path(".project-audit.json"));if(!raw||raw===before)throw new Error("Audit did not write a fresh report");this.audit=parse(raw);this.error="";if(!automatic||this.audit.status==="FAIL")notify({title:"Project audit finished",body:this.audit.status||"See QA"});}catch(e){this.error=String(e).slice(0,220);}finally{this.auditBusy=false;cx.notify();}});
  }
  text(t,s,size=12,color){return div().min_w(0).text_size(size).text_color(color||t.foreground).child(String(s));}
  btn(t,id,label,active,fn){return div().id(id).cursor_pointer().px(8).py(5).rounded(5).bg(active?t.selected:t.raised).text_size(11).text_color(active?t.accent:t.foreground).hover(s=>s.bg(t.hover)).on_click((_e,cx)=>fn(cx)).child(label);}
  render(cx){
    const t=theme(),b=this.board;const root=v_flex().id("project-root").size_full().min_w(0).bg(t.surface).p(10).gap(7);
    root.child(h_flex().items_center().gap(8).child(this.text(t,"Jarvis Translate",16)).child(div().flex_1()).child(this.btn(t,"refresh","Refresh",false,cx=>this.reload(cx))));
    if(this.error)root.child(this.text(t,this.error,12,t.blocked));if(!b)return root.child(this.text(t,"Loading project files...",12,t.muted));
    const outstanding=[...(b.outstanding||[])].sort((a,b)=>a.priority.localeCompare(b.priority)),recs=[...(b.recommendations||[])].sort((a,b)=>a.priority.localeCompare(b.priority)),verified=b.verified||[];
    root.child(this.text(t,b.baseline||"",11,t.muted)).child(this.text(t,`${outstanding.filter(x=>x.state!=="Done").length} outstanding | ${recs.filter(x=>this.decisions[x.id]?.revision!==x.revision).length} decisions needed | ${verified.length} verified milestones`,11,t.accent));
    if(this.audit)root.child(this.text(t,"QA: "+this.audit.status,11,this.audit.status==="FAIL"?t.blocked:t.muted));
    root.child(h_flex().gap(3).children(sections.map(s=>this.btn(t,"section-"+s,s,this.tab===s,cx=>{this.tab=s;cx.notify();}))));
    const body=v_flex().id("project-scroll-"+this.tab).flex_1().min_h(0).min_w(0).overflow_y_scrollbar().gap(7);
    if(this.tab==="Outstanding"){
      body.child(this.text(t,b.goal,12,t.muted));
      for(const x of outstanding){const tone=x.state==="Blocked"?t.blocked:x.state==="Done"?t.done:t.accent;body.child(v_flex().p(8).gap(4).rounded(6).bg(t.raised).child(this.text(t,`${x.priority} / ${x.id} / ${x.state}`,11,tone)).child(this.text(t,x.title,13)).child(this.text(t,x.next,12,t.muted)));}
      body.child(this.text(t,"Verified milestones",13,t.done));for(const x of verified)body.child(this.text(t,"+ "+x,12,t.muted));
    }else if(this.tab==="Recommendations"){
      body.child(this.text(t,"Approve, defer or reject individual proposals. These decisions do not grant live access or authorise production release.",12,t.muted));
      for(const x of recs){const d=this.decisions[x.id];const current=d?.revision===x.revision?d.decision:"Needs decision";body.child(v_flex().p(8).gap(5).rounded(6).bg(t.raised).child(this.text(t,`${x.priority} / ${x.id} / ${current}`,11,current==="Approved"?t.done:t.accent)).child(this.text(t,x.title,13)).child(this.text(t,x.reason,12,t.muted)).child(h_flex().gap(5).children(["Approved","Deferred","Rejected"].map(choice=>this.btn(t,x.id+choice,choice==="Approved"?"Approve":choice==="Deferred"?"Defer":"Reject",current===choice,cx=>this.decide(x,choice,cx))))));}
    }else if(this.tab==="QA"){
      body.child(this.btn(t,"audit-run",this.auditBusy?"Audit running...":"Run deterministic audit",false,cx=>this.runAudit(cx))).child(this.text(t,"Runs every 15 minutes while this mod is loaded; no paid AI calls. Actual device and connected-service acceptance are separate.",12,t.muted));
      if(this.audit){body.child(this.text(t,this.audit.status||"Unknown",14,this.audit.status==="FAIL"?t.blocked:t.done)).child(this.text(t,this.audit.recorded_at||"",11,t.muted));for(const x of this.audit.checks||[])body.child(v_flex().p(7).rounded(5).bg(t.raised).gap(3).child(this.text(t,x.name+" / "+x.status,12,x.status==="PASS"?t.done:t.blocked)).child(this.text(t,x.detail||"",11,t.muted)));}else body.child(this.text(t,"No local audit recorded yet.",12,t.muted));
    }else{body.child(TextView.markdown("project-doc-"+this.tab,this.docs[this.tab]||"Document not available"));}
    root.child(body);return root;
  }
}
