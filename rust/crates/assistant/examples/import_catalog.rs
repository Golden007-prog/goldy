//! One-time, reproducible import of the project's public catalogs. The Rust library uses the
//! checked-in TSV files and does not require a Kotlin compiler or a checkout of the old app.
use regex::Regex;
use std::{collections::BTreeMap, env, fs, path::PathBuf};

fn strings(input: &str) -> Vec<&str> {
    static QUOTES: std::sync::LazyLock<Regex> =
        std::sync::LazyLock::new(|| Regex::new(r#""([^"\n]*)""#).unwrap());
    QUOTES
        .captures_iter(input)
        .map(|c| c.get(1).unwrap().as_str())
        .collect()
}
fn block<'a>(input: &'a str, name: &str) -> Vec<&'a str> {
    strings(
        input
            .split_once(name)
            .unwrap()
            .1
            .split_once('(')
            .unwrap()
            .1
            .split_once(')')
            .unwrap()
            .0,
    )
}
fn write(name: &str, rows: Vec<String>, count: Option<usize>) {
    if let Some(n) = count {
        assert_eq!(rows.len(), n, "{name}");
    }
    for row in &rows {
        assert!(
            !row.trim().is_empty() && !row.contains(['\n', '\r']) && row.trim_end() == row,
            "invalid {name}: {row}"
        );
    }
    println!("{name}: {}", rows.len());
    let dest = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("data")
        .join(format!("{name}.tsv"));
    fs::write(dest, rows.join("\n") + "\n").unwrap();
}
fn main() {
    let project = env::args_os()
        .nth(1)
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../.."));
    let source = project.join("shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp");
    let read = |file: &str| fs::read_to_string(source.join(format!("{file}.kt"))).unwrap();
    let brain = |name: &str| read(&format!("brain/{name}"));
    let basic = brain("BasicActions90kEngine");
    let mut wakes = block(&basic, "private val WAKE_TOKENS");
    wakes.sort_by_key(|s| std::cmp::Reverse(s.len()));
    write("wake", wakes.into_iter().map(String::from).collect(), None);
    let mut aliases = BTreeMap::new();
    let clock = brain("ClockQuestions");
    for (var, command) in [
        ("private val date = setOf", "date"),
        ("private val extra = setOf", "time"),
    ] {
        for alias in block(&clock, var) {
            aliases.insert(alias.to_owned(), command.to_owned());
        }
    }
    let utterances = Regex::new(r#"(?s)\b(?:listen|hear)\(("[^)]*)\)"#).unwrap();
    for text in [&basic, &brain("EverydaySpeech")] {
        for capture in utterances.captures_iter(text) {
            let fields = strings(&capture[1]);
            for alias in &fields[1..] {
                aliases.insert(alias.to_lowercase(), fields[0].to_owned());
            }
        }
    }
    write(
        "phrases",
        aliases
            .iter()
            .map(|(alias, name)| format!("{alias}\t{name}"))
            .collect(),
        None,
    );
    let apps: Vec<_> = basic
        .lines()
        .filter_map(|s| s.trim().strip_prefix("KnownAppEntry(listOf("))
        .map(|line| {
            let (aliases, target) = line.split_once("), ").unwrap();
            let info = strings(target);
            format!("{}\t{}\t{}", info[0], info[1], strings(aliases).join("|"))
        })
        .collect();
    write("apps", apps, Some(255));
    let groups = Regex::new(r#"(?s)group\("([^"]+)", "([^"]+)", """(.*?)"""\)"#).unwrap();
    let mut routines = Vec::new();
    for file in ["GoalRoutines", "MoreGoalRoutines"] {
        for c in groups.captures_iter(&brain(file)) {
            for row in c[3].trim().lines() {
                assert_eq!(row.matches('|').count(), 2);
                routines.push(format!(
                    "{}\t{}\t{}",
                    &c[1],
                    &c[2],
                    row.trim().replace('|', "\t")
                ));
            }
        }
    }
    write("routines", routines, Some(420));
    let model = read("model/ConsumerModels");
    let mut rows: Vec<_> = model
        .lines()
        .filter(|s| s.trim().starts_with("SkillLesson(\""))
        .map(strings)
        .collect();
    let planner = brain("LifePlanner");
    let replacements = Regex::new(r#"(?s)"([^"]+)" -> lesson\.copy\((.*?)\)"#).unwrap();
    let field = Regex::new(r#"(title|provider|duration|url) = "([^"]+)""#).unwrap();
    for c in replacements.captures_iter(&planner) {
        let row = rows.iter_mut().find(|v| v[0] == &c[1]).unwrap();
        for m in field.captures_iter(c.get(2).unwrap().as_str()) {
            let index = match &m[1] {
                "title" => 2,
                "provider" => 3,
                "duration" => 4,
                "url" => 5,
                _ => unreachable!(),
            };
            row[index] = m.get(2).unwrap().as_str();
        }
    }
    let lessons = rows.iter().map(|v| v.join("\t")).collect();
    write("lessons", lessons, Some(17));
    let starter = brain("GoalStarter");
    let starter = starter.split_once("val tasks = when (area)").unwrap().1;
    let starter = Regex::new(r"GoalArea\.Skills -> if [^\n]+\n +")
        .unwrap()
        .replace(starter, "GoalArea.Video -> ")
        .replace("else listOf(", "GoalArea.Skills -> listOf(");
    let mut daily = Vec::new();
    for row in Regex::new(r"(?s)GoalArea\.(\w+) -> listOf\((.*?)\)")
        .unwrap()
        .captures_iter(&starter)
    {
        let tasks = strings(&row[2]);
        assert_eq!(tasks.len(), 7);
        daily.push(format!("{}\t{}", row[1].to_lowercase(), tasks.join("\t")));
    }
    write("starter", daily, Some(8));
    let aliases = brain("ScenarioSpeech");
    let selected = aliases
        .split_once("private val aliases = mapOf(")
        .unwrap()
        .1
        .split_once(')')
        .unwrap()
        .0;
    let aliases = Regex::new(r#""([^"]+)" to "([^"]+)""#)
        .unwrap()
        .captures_iter(selected)
        .map(|v| format!("{}\t{}", &v[1], &v[2]))
        .collect();
    write("reminders", aliases, None);
    let travel = read("ui/OfflineAccessSheet");
    let mut phrases = vec![format!(
        "en-IN\t{}",
        block(&travel, "val prompts = listOf").join("\t")
    )];
    for row in travel.lines().filter(|s| s.contains(" to listOf(")) {
        phrases.push(strings(row).join("\t"));
    }
    write("travel", phrases, Some(13));
    let notice = brain("NoticeDigest");
    let mut profiles = Vec::new();
    let reasons = Regex::new(r"Type\.([A-Z_]+)").unwrap();
    for c in Regex::new(r#"(?s)allow\("([^"]+)",\s*(true|false),([^)]+)\)"#)
        .unwrap()
        .captures_iter(&notice)
    {
        let list = reasons
            .captures_iter(&c[3])
            .map(|c| c[1].to_string())
            .collect::<Vec<_>>()
            .join("|");
        for app in c[1].split('|') {
            profiles.push(format!("{app}\t{}\t{list}", &c[2]));
        }
    }
    write("alert_profiles", profiles, None);
    let tags = Regex::new(r"Type\.([A-Z_]+) to listOf\(([^)]+)\)")
        .unwrap()
        .captures_iter(&notice)
        .map(|c| format!("{}\t{}", &c[1], strings(&c[2]).join("|")))
        .collect();
    write("alert_tags", tags, Some(13));
    let shortcuts = brain("AppShortcuts");
    let entries = Regex::new(
        r#"(?s)(\w+)\(ShortcutGroup\.(\w+), "([^"]+)", "([^"]+)", ShortcutForm\.(\w+),([^)]+)\)"#,
    )
    .unwrap();
    let rows = entries
        .captures_iter(&shortcuts)
        .map(|c| {
            let words = strings(&c[6]);
            format!(
                "{}\t{}\t{}\t{}\t{}\t{}\t{}\t{}",
                &c[1],
                &c[2],
                &c[3],
                &c[4],
                &c[5],
                words[0],
                words.get(1).unwrap_or(&""),
                words.get(2).unwrap_or(&"-")
            )
        })
        .collect();
    write("shortcuts", rows, Some(36));
    let mut topics = Vec::new();
    let units = Regex::new(r#"(?s)unit\((\w+), "([^"]+)", "([^"]+)", """(.*?)"""\)"#).unwrap();
    for c in units.captures_iter(&brain("DiscoveryTopics")) {
        for item in c[4].trim().lines().flat_map(|row| row.trim().split('|')) {
            topics.push(format!("{}\t{}\t{}\t{}", &c[1], &c[2], item, &c[3]));
        }
    }
    write("topics", topics, Some(840));
    let routes = brain("DiscoveryRoutes");
    let purposes = routes
        .lines()
        .filter(|s| s.contains(", DiscoverySection."))
        .map(|line| {
            let fields = strings(line);
            let arg = |prefix: &str| {
                line.split_once(prefix)
                    .map(|(_, v)| v.split([',', ')']).next().unwrap())
            };
            let destination = arg("Resource.").or_else(|| arg("AppShortcut.")).unwrap();
            format!(
                "{}\t{}\t{}\t{}\t{}\t{}",
                fields[0],
                fields[1],
                fields[2],
                arg("Fit.").unwrap_or("Any"),
                fields.get(3).unwrap_or(&""),
                destination
            )
        })
        .collect();
    write("purposes", purposes, Some(46));
    let mut tools = Vec::new();
    let mut styles = Vec::new();
    let enums = Regex::new(r#"(?m)^    [A-Z]\w+\("(.*\n        .*)\)"#).unwrap();
    for c in enums.captures_iter(&brain("GoalCoach")) {
        tools.push(strings(&c[0]).join("\t"));
    }
    for c in enums.captures_iter(&brain("ActivityWeek")) {
        let (start, rest) = c[0].split_once(", listOf(").unwrap();
        let duration = start.rsplit_once(", ").unwrap().1;
        let days = rest.split_once(')').unwrap().0;
        styles.push(format!("{}\t{duration}\t{days}", strings(&c[0]).join("\t")));
    }
    write("coach", tools, Some(20));
    write("styles", styles, Some(10));
    let catalog = read("model/LanguageAndVoiceCatalog");
    let languages = catalog
        .lines()
        .filter_map(|line| {
            let (group, _) = line.trim().split_once("(\"")?;
            if !["core", "reg", "glob"].contains(&group) {
                return None;
            }
            let mut args = strings(line);
            if group == "core" {
                args.insert(3, args[0]);
            }
            args.resize(6, "en-IN");
            Some(format!(
                "{}\t{}\t{}",
                group,
                args.join("\t"),
                line.contains("true)")
            ))
        })
        .collect();
    write("languages", languages, Some(232));
    let mut voices = vec!["cloned_owner\tcloned".to_owned()];
    for (section, model) in [
        ("private val V4_FLASH_IDS", "bulbul:v4-flash"),
        ("private val V3_STUDIO_IDS", "bulbul:v3"),
    ] {
        for id in block(&catalog, section) {
            voices.push(format!("{id}\t{model}"));
        }
    }
    write("voices", voices, Some(260));
}
