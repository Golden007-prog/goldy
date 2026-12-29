//! Native, offline entry point. No provider keys, real actions or microphone permissions.
mod coach;
mod export;
use goldy_core::{Goldy, cursor, dispatch_json, policy, voice};
use std::{
    env,
    io::{self, BufRead, Read},
    process::ExitCode,
    time::{SystemTime, UNIX_EPOCH},
};

fn run() -> Result<(), String> {
    let mut args = env::args().skip(1);
    let Some(cmd) = args.next() else {
        return Err("Try goldy-cli help".into());
    };
    let mut app = Goldy::new("offline")?;
    let ask = |app: &mut Goldy, question: &str| -> Result<(), String> {
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map_err(|e| e.to_string())?;
        let offset = env::var("GOLDY_UTC_OFFSET_MINUTES")
            .unwrap_or_else(|_| "0".into())
            .parse::<i32>()
            .ok()
            .filter(|v| (-840..=840).contains(v))
            .ok_or("Invalid UTC offset")?;
        let output = app.typed(question, now.as_millis() as i64, offset);
        println!("{}", output.text);
        Ok(())
    };
    match cmd.as_str() {
        "ask" => ask(&mut app, &args.collect::<Vec<_>>().join(" "))?,
        "chat" => {
            for line in io::stdin().lock().lines() {
                let line = line.map_err(|e| e.to_string())?;
                if line == "/quit" {
                    break;
                }
                ask(&mut app, &line)?;
            }
        }
        "compare" => {
            let values = args.collect::<Vec<_>>();
            if values.len() != 3 {
                return Err("Pass online, delivery and local shop prices.".into());
            }
            println!("{}", policy::compare(&values[0], &values[1], &values[2])?);
        }
        "practice" => {
            let mut script = args.collect::<Vec<_>>();
            if script.is_empty() {
                script = [
                    "Show the cursor",
                    "Point to Search",
                    "The second one",
                    "No, the one above",
                    "What does this do?",
                    "Tap it",
                    "Type photosynthesis",
                    "Replace it with plant respiration",
                    "Scroll down a little",
                    "Show me the second result",
                    "Open that result",
                    "I’ll take over",
                    "Goldy stop",
                ]
                .into_iter()
                .map(str::to_owned)
                .collect();
            }
            for (index, input) in script.iter().enumerate() {
                let scene = app.practice(input, index as u64 * 1000);
                println!("{:02}  {}", index + 1, scene.feedback);
                if policy::decision(input) == "stop" {
                    break;
                }
            }
        }
        "export-tasks" => {
            export::write_csv(io::BufWriter::new(io::stdout().lock())).map_err(|e| e.to_string())?
        }
        "tasks" => {
            let query = args.collect::<Vec<_>>().join(" ");
            let page = goldy_core::exercises::browse(&query, None, 0, 12);
            println!("{} matching exercises", page.total);
            for c in page.items {
                println!("#{}  {} · {}", c.id, c.kind, c.title);
            }
        }
        "task" => {
            let id = args
                .next()
                .and_then(|v| v.parse::<usize>().ok())
                .ok_or("Choose a number with tasks.")?;
            let mut steps: Vec<_> = args.collect();
            if steps.is_empty() {
                steps = [
                    "Hey Goldy, point to Search",
                    "A little left",
                    "Tap that",
                    "Create draft",
                ]
                .map(String::from)
                .into();
            }
            if steps.len() > 48 {
                return Err("Use at most 48 steps.".into());
            }
            for n in 0..steps.len() {
                let state = goldy_core::exercises::play(id, &steps[..=n])
                    .ok_or("Unknown exercise or invalid command.")?;
                if n == 0 {
                    println!("{} · {}", state.card.kind, state.card.title);
                }
                println!("{}", state.feedback);
                if !state.output.is_empty() && n + 1 == steps.len() {
                    println!("\n{}", state.output);
                }
                if state.stopped {
                    break;
                }
            }
        }
        "json" | "cursor" => {
            let mut text = String::new();
            io::stdin()
                .take((goldy_core::MAX_REQUEST + 1) as u64)
                .read_to_string(&mut text)
                .map_err(|e| e.to_string())?;
            if text.len() > goldy_core::MAX_REQUEST {
                return Err("Input too large.".into());
            }
            println!(
                "{}",
                if cmd == "cursor" {
                    cursor::handle_json(&text)
                } else {
                    dispatch_json(&text)
                }
            );
        }
        "check-voice" => coach::check(args.collect())?,
        "coach" => {
            // Only a synthetic, silent rehearsal. No files, enrollment or calls to a provider.
            let mut audio = voice::encode_wav(&[0; 16000]);
            let result = voice::rehearsal(
                &mut audio,
                voice::TrialMode::Command {
                    reject_overlap: true,
                },
                None,
                &mut |_| None,
            );
            println!("{}", result.message());
        }
        "catalog" => {
            let category = args.next().ok_or("Supply a collection.")?;
            let query = args.collect::<Vec<_>>().join(" ");
            println!("{}", goldy_core::catalog::search(&category, &query)?);
        }
        "help" | "--help" | "-h" => println!(
            "Goldy {} (build {})\n\nask TEXT     One offline question\nchat         In-memory local session; /quit to finish\nexport-tasks Write every exercise and sample draft to CSV on stdout\ntasks QUERY  Browse paired activities by name or #ID\ntask ID      Replay an exercise with optional quoted commands\npractice     A local cursor lesson, or pass one quoted request per step\ncoach        Check the no-enrollment path with synthetic silence\ncheck-voice  Check two local WAVs with --temporary-enrollment READING.wav CHECK.wav\ncompare      Compare three supplied rupee amounts\ncatalog      Search languages, voices, topics, apps, lessons or routines\njson         Read a single JSON request on stdin\ncursor       Read a cursor operation on stdin\n\nThe clock defaults to UTC. Set GOLDY_UTC_OFFSET_MINUTES to use a local offset.",
            goldy_core::VERSION,
            goldy_core::build_number()
        ),
        _ => return Err("Unknown command. Try goldy-cli help.".into()),
    }
    Ok(())
}

fn main() -> ExitCode {
    match run() {
        Ok(()) => ExitCode::SUCCESS,
        Err(e) => {
            eprintln!("{e}");
            ExitCode::FAILURE
        }
    }
}
