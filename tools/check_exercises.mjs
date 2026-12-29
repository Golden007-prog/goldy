// Run the exported page's own JavaScript against a small event/DOM adapter.
// This tests the actual Wasm and callback behavior, not graphical layout.
import assert from "node:assert/strict";
import {createHash} from "node:crypto";
import {readFileSync} from "node:fs";
import {runInNewContext} from "node:vm";
import {Goldy} from "../rust/edge/runtime.mjs";

const html = readFileSync(process.argv[2] ?? new URL("../build/Goldy-exercises.html", import.meta.url), "utf8");
const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];
const style = html.match(/<style>([\s\S]*?)<\/style>/)[1];
const csp = html.match(/http-equiv="Content-Security-Policy" content="([^"]+)"/)[1];
for (const [kind, text] of [["script",script],["style",style]]) {
  const hash = createHash("sha256").update(text).digest("base64");
  assert(csp.includes(kind + "-src 'sha256-" + hash + "'"));
}
assert(csp.includes("default-src 'none'") && csp.includes("connect-src 'none'"));
assert(csp.includes("form-action 'none'") && csp.includes("'wasm-unsafe-eval'"));
assert(!/unsafe-inline|'unsafe-eval'|https?:/.test(csp));
assert(!/localStorage|sessionStorage|indexedDB|getUserMedia|\.innerHTML|\bfetch\(/.test(script));
assert(!/<(?:link|img|script|iframe)\b[^>]+(?:src|href)="(?:https?:)?\/\//i.test(html));
const base64 = html.match(/<template id="module">([A-Za-z0-9+/=]+)<\/template>/)[1];
const bytes = Buffer.from(base64, "base64");
if (process.argv[3]) assert(bytes.equals(readFileSync(process.argv[3])), "Unexpected Wasm build");
assert.deepEqual(WebAssembly.Module.imports(new WebAssembly.Module(bytes)),[]);
const rust = await Goldy.load(bytes);
const exercise = (id,commands = []) => rust.request({op:"exercise",id,commands}).result;
const catalog = rust.request({op:"exercises"}).result;
assert.equal(catalog.available,62370);
assert.equal(catalog.groups.length,14);
let combinations = 0;
for (let group=0; group<catalog.groups.length; group++) {
  const response = rust.request({op:"exercises",group,limit:1});
  const expected = group < 7 ? 7140 : 1770;
  assert(response.ok);
  assert.equal(response.result.total,expected);
  assert.equal(response.result.items[0].group,group);
  combinations += expected;
}
assert.equal(combinations,catalog.available);
assert.equal(rust.request({op:"exercise",id:0}).ok,false);
assert.equal(rust.request({op:"exercise",id:1,commands:Array(49).fill("The first one")}).ok,false);
console.log("PASS offline CSP, Wasm identity, zero imports, 14 groups and 62,370 pairs");

class Element {
  constructor() {
    this.value = this.textContent = "";
    this.attributes = {};
    this.children = [];
    this.dataset = {};
  }
  append(...nodes) { this.children.push(...nodes); }
  replaceChildren(...nodes) { this.children = nodes; }
  setAttribute(k,v) { this.attributes[k] = String(v); }
  remove() { this.removed = true; }
  focus() { this.focused = true; }
  scrollIntoView() {}
  click() {
    assert(!this.hidden && !this.disabled,"Requested control should be available");
    this.onclick();
  }
}
const ui = {};
for (const [, before, id, after] of html.matchAll(/<(\w+\b[^>]*?)\bid="([^"]+)"([^>]*)>/g)) {
  assert(!ui[id],"ID must be unique");
  const node = new Element();
  node.disabled = /\bdisabled\b/.test(before+after);
  node.hidden = /\bhidden\b/.test(before+after);
  ui[id] = node;
}
ui.module.content = {textContent:base64};
const handlers = {};
const addEventListener = (name,fn) => {handlers[name] = fn;};
const document = {
  hidden:false, addEventListener,
  getElementById(id) { assert(ui[id],"Unknown element " + id); return ui[id]; },
  createElement() { return new Element(); }
};
let now = 0, timer;
const sandbox = {
  document, window:{addEventListener}, WebAssembly, TextEncoder,TextDecoder,atob,
  setTimeout(fn,ms) { timer={fn,ms}; return timer; },
  clearTimeout(t) { if (t === timer) timer=null; },
  performance:{now:() => now}
};
await runInNewContext(script,sandbox);
function ready() {
  assert(!ui.workspace.hidden && ui.load.hidden,ui.load.textContent);
}
function click(id) {
  ui[id].click();
  ready();
}
function submit(form,field,text) {
  let prevented=false;
  ui[field].value=text;
  ui[form].onsubmit({preventDefault(){prevented=true;}});
  assert(prevented);
  ready();
}
function command(text) {
  submit("commandForm","command",text);
  assert.equal(ui.command.value,"");
}
function search(text) {submit("filters","query",text);}
function expectFrame(id,steps) {
  const frame = exercise(id,steps);
  assert.equal(ui.heading.textContent,frame.card.kind);
  assert.equal(ui.feedback.textContent,frame.feedback);
  assert.equal(ui.first.textContent,frame.card.left);
  assert.equal(ui.second.textContent,frame.card.right);
  assert.equal(ui.left.attributes["aria-pressed"],String(frame.target===0));
  assert.equal(ui.right.attributes["aria-pressed"],String(frame.target===1));
  assert.equal(ui.mat.dataset.choosing,String(frame.choosing));
  assert.equal(ui.detail.hidden,frame.opened===null);
  assert.equal(ui.output.textContent,frame.output);
  assert.equal(ui.run.disabled,frame.stopped);
}
ready();
expectFrame(1,[]);
assert.equal(ui.list.children.length,6);
assert.equal(ui.group.children.length,14);
const five = ["Hey Goldy, point to Search","A little left","Tap that","I’ll take over","Goldy stop"];
const ids = ["point","adjust","tap","yield","finish"];
for (const [index, id] of ids.entries()) {
  click(id);
  expectFrame(1,five.slice(0,index+1));
}
assert(ui.left.disabled && ui.right.disabled && ui.run.disabled);
command("Tap that");
expectFrame(1,five);
click("start");
for (const [index, words] of five.entries()) {
  command(words);
  expectFrame(1,five.slice(0,index+1));
}
console.log("PASS five commands by touch and text, pause, Stop and late input");

click("start");
click("point");
click("moveRight");
click("moveLeft");
click("explain");
click("tap");
click("draft");
assert(ui.output.textContent.includes(ui.first.textContent));
assert(ui.output.textContent.includes(ui.second.textContent));
click("yield");
assert(!ui.resume.hidden && ui.left.disabled);
click("resume");
click("undo");
assert.equal(ui.output.textContent,"");
click("right");
command("Tap Pay");
expectFrame(1,["The second one","Tap Pay"]);
command("Tap that");
assert(ui.detail.hidden);
click("left");
assert.equal(timer.ms,15000);
now+=16000;
command("Tap that");
assert(ui.detail.hidden && ui.draft.hidden);
click("right");
timer.fn();
expectFrame(1,["The second one","Expire"]);
click("left");
ui.command.value="unsent sample";
document.hidden=true;
handlers.visibilitychange();
assert.equal(ui.command.value,"");
assert.equal(ui.left.attributes["aria-pressed"],"false");
document.hidden=false;
click("restart");
for(let n=0;n<49;n++) command("The first one");
assert(ui.run.disabled);
console.log("PASS corrections, draft/undo, refusal, expiry, hidden tab and command limit");

click("next"); assert.equal(ui.list.children[0].dataset.id,"7");
click("prev"); assert.equal(ui.list.children[0].dataset.id,"1");
search("fractions");
assert(ui.list.children.length > 0);
search("zzzznomatchingcards");
assert(!ui.empty.hidden && ui.pick.disabled);
click("resetFilters");
ui.group.value="13";
ui.group.onchange();
assert(ui.range.textContent.endsWith("1,770"));
click("pick");
assert(ui.topic.textContent.includes(catalog.groups[13]));
click("clear");
search("#62370");
assert.equal(ui.list.children.length,1);
ui.list.children[0].click();
expectFrame(62370,[]);
search("1"); ui.list.children[0].click();
click("left"); click("tap");
command("ड्राफ्ट बनाओ");
assert(ui.output.textContent.length>0);
handlers.pagehide();
assert.equal(ui.output.textContent,"");
assert.equal(ui.query.value,"");
assert(ui.run.disabled);
console.log("PASS pagination, search, task numbers, group filters, multilingual draft and page exit");
