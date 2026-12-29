import {readFileSync} from "node:fs";
import { Goldy } from "../rust/edge/runtime.mjs";
const engine=await Goldy.load(readFileSync(process.argv[2]));
const examples=JSON.parse(readFileSync(0,'utf8'));
console.log(JSON.stringify(examples.map(input=>engine.request(input))));
