//! Bounded local arithmetic. Rates are explicit offline examples, never provider quotes.
use crate::safety::{digits, normalized};

pub(crate) fn fmt(value: f64) -> String {
    let abs = value.abs();
    if abs >= 1e14 {
        return value.to_string();
    }
    let precision = if abs < 0.01 { 6 } else { 2 };
    let scale = if precision == 6 { 1_000_000. } else { 100. };
    let rounded = (value * scale).round() / scale;
    if rounded == 0.0 {
        return if value == 0.0 {
            "0".into()
        } else {
            value.to_string()
        };
    }
    let text = format!("{rounded:.precision$}");
    text.trim_end_matches('0').trim_end_matches('.').to_owned()
}

/// Validate both 1,234,567 and 12,34,567 before removing any separators.
pub(crate) fn ungroup(q: &str) -> Option<String> {
    if !q.contains(',') {
        return Some(q.to_owned());
    }
    for token in pattern!(r"[0-9,]+").find_iter(q) {
        if token.as_str().contains(',')
            && !pattern!(r"^(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,2}(?:,[0-9]{2})+,[0-9]{3})$")
                .is_match(token.as_str())
        {
            return None;
        }
    }
    Some(q.replace(',', ""))
}

pub(crate) fn amount(raw: &str) -> Option<f64> {
    let small = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen";
    let tens = "twenty thirty forty fifty sixty seventy eighty ninety";
    let small_number = |text: &str| small.split(' ').position(|n| n == text);
    if let Some(n) = small_number(raw) {
        return Some(n as f64);
    }
    let mut words = raw.split([' ', '-']);
    let first = words.next()?;
    if let Some(i) = tens.split(' ').position(|n| n == first) {
        let units = match words.next() {
            None => 0,
            Some(s) => small_number(s).filter(|n| (1..=9).contains(n))?,
        };
        if words.next().is_some() {
            return None;
        }
        return Some(((i + 2) * 10 + units) as f64);
    }
    pattern!(r"^[0-9]{1,14}(?:\.[0-9]{1,9})?$")
        .is_match(raw)
        .then(|| raw.parse().ok())
        .flatten()
}

pub(crate) fn expand(q: &str) -> String {
    let scaled = pattern!(
        r"\b([0-9]+(?:\.[0-9]+)?|(?:twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)(?:[ -](?:one|two|three|four|five|six|seven|eight|nine))?|zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen)\s*(thousand|hazar|हजार|lakh|lac|लाख|crore|करोड़)s?\b"
    );
    scaled
        .replace_all(q, |c: &regex::Captures| {
            let Some(n) = amount(&c[1]) else {
                return c[0].to_owned();
            };
            let value = n * match &c[2] {
                "thousand" | "hazar" | "हजार" => 1000.,
                "lakh" | "lac" | "लाख" => 100_000.,
                _ => 10_000_000.,
            };
            if value > 1e13 || (value * 100. - (value * 100.).round()).abs() > 0.001 {
                c[0].to_owned()
            } else {
                fmt(value)
            }
        })
        .into_owned()
}

type Unit = (&'static str, &'static str, f64);
fn unit(name: &str) -> Option<Unit> {
    Some(match name {
        "km" | "kms" | "kilometer" | "kilometers" | "kilometre" | "kilometres" => {
            ("km", "length", 1000.)
        }
        "mi" | "mile" | "miles" => ("mi", "length", 1609.344),
        "m" | "meter" | "meters" | "metre" | "metres" => ("m", "length", 1.),
        "cm" | "centimeter" | "centimeters" | "centimetre" | "centimetres" => {
            ("cm", "length", 0.01)
        }
        "mm" | "millimeter" | "millimetres" | "millimeters" => ("mm", "length", 0.001),
        "in" | "inch" | "inches" => ("in", "length", 0.0254),
        "ft" | "foot" | "feet" => ("ft", "length", 0.3048),
        "yard" | "yards" | "yd" => ("yd", "length", 0.9144),
        "kg" | "kgs" | "kilogram" | "kilograms" => ("kg", "mass", 1.),
        "lb" | "lbs" | "pound" | "pounds" => ("lb", "mass", 0.45359237),
        "g" | "gram" | "grams" => ("g", "mass", 0.001),
        "oz" | "ounce" | "ounces" => ("oz", "mass", 0.028349523125),
        "l" | "liter" | "litre" | "litres" | "liters" => ("L", "volume", 1.),
        "ml" | "millilitres" | "milliliters" => ("ml", "volume", 0.001),
        "us gal" | "gal" | "gallon" | "gallons" => ("US gal", "volume", 3.785411784),
        "us fl oz" | "fl oz" | "fluid ounce" | "fluid ounces" => {
            ("US fl oz", "volume", 0.0295735295625)
        }
        "c" | "°c" | "celsius" => ("°C", "temperature", 1.),
        "f" | "°f" | "fahrenheit" => ("°F", "temperature", 1.),
        "sq ft" | "sqft" | "square feet" | "square foot" | "ft²" | "ft2" => {
            ("sq ft", "area", 0.09290304)
        }
        "sq m" | "sqm" | "m²" | "m2" | "sq meter" | "sq meters" | "sq metre" | "sq metres"
        | "square meter" | "square meters" | "square metre" | "square metres" => {
            ("sq m", "area", 1.)
        }
        "acre" | "acres" => ("acres", "area", 4046.8564224),
        "ha" | "hectare" | "hectares" => ("ha", "area", 10000.),
        "km/h" | "kph" | "kmph" | "km per hour" | "kilometers per hour" | "kilometres per hour" => {
            ("km/h", "speed", 1.)
        }
        "mph" | "miles per hour" => ("mph", "speed", 1.609344),
        "m/s" | "metres per second" => ("m/s", "speed", 3.6),
        "s" | "sec" | "secs" | "second" | "seconds" => ("s", "duration", 1.),
        "min" | "minute" | "minutes" | "mins" => ("min", "duration", 60.),
        "hr" | "hours" | "hour" | "h" | "hrs" => ("h", "duration", 3600.),
        "days" | "day" => ("days", "duration", 86400.),
        "mb" | "megabyte" | "megabytes" => ("MB", "bytes", 1e6),
        "gb" | "gigabyte" | "gigabytes" => ("GB", "bytes", 1e9),
        "mib" => ("MiB", "bytes", 1_048_576.),
        "gib" => ("GiB", "bytes", 1_073_741_824.),
        "usd" | "dollars" | "dollar" => ("USD", "example", 84.5),
        "eur" | "euro" | "euros" => ("EUR", "example", 91.8),
        "gbp" => ("GBP", "example", 107.2),
        "inr" | "rupee" | "rupees" => ("INR", "rupee", 1.),
        "aed" | "dirham" | "dirhams" => ("AED", "reference", 1. / 0.039534),
        "sgd" | "singapore dollar" | "singapore dollars" => {
            ("SGD", "reference", 2.82674 / 0.039534)
        }
        "jpy" | "yen" => ("JPY", "reference", 0.022687 / 0.039534),
        "aud" | "australian dollar" | "australian dollars" => {
            ("AUD", "reference", 2.395786 / 0.039534)
        }
        "cad" | "canadian dollar" | "canadian dollars" => ("CAD", "reference", 2.560661 / 0.039534),
        _ => return None,
    })
}

fn conversion(q: &str) -> Option<String> {
    let m=pattern!(r"^(?:convert )?(-?[0-9]{1,14}(?:\.[0-9]{1,9})?) *([a-z0-9²°/ ]{1,24}) (?:to|in|into) ([a-z0-9²°/ ]{1,24})$").captures(q)?;
    let n = m[1].parse::<f64>().ok()?;
    let mut from = unit(&m[2])?;
    let mut to = unit(&m[3])?;
    if from.0 == "oz" && to.1 == "volume" {
        from = unit("fl oz")?;
    }
    if to.0 == "oz" && from.1 == "volume" {
        to = unit("fl oz")?;
    }
    if from.0 == to.0 {
        return None;
    }
    let note = match (from.1, to.1) {
        ("rupee", "example") | ("example", "rupee") => " (example rate, offline)",
        ("rupee", "reference") | ("reference", "rupee") => " (estimate · 25 Dec 2026)",
        (a, b) if a == b && !matches!(a, "reference" | "example") => "",
        _ => return None,
    };
    let result = match from.0 {
        "°C" => n * 9. / 5. + 32.,
        "°F" => (n - 32.) * 5. / 9.,
        _ => n * from.2 / to.2,
    };
    Some(format!(
        "{} {} = {} {}{note}",
        fmt(n),
        from.0,
        fmt(result),
        to.0
    ))
}

fn projection(q: &str) -> Option<String> {
    let m=pattern!(r"^(emi|sip|compound interest)(?: for| on| of)? (?:inr )?([0-9]{1,14}(?:\.[0-9]{1,2})?)(?: rupees?| inr)?( per month| monthly)? at ([0-9]{1,3}(?:\.[0-9]{1,6})?) *(?:%|percent)(?: per year| pa| annual)? for ([0-9]{1,3}) (years?|months?|yrs?|mos?)$").captures(q)?;
    if m.get(3).is_some() && &m[1] != "sip" {
        return None;
    }
    let p = amount(&m[2])?;
    let annual = amount(&m[4])? / 100.;
    let count = amount(&m[5])? * if m[6].starts_with('y') { 12. } else { 1. };
    if p <= 0. || annual > 1. || !(1.0..=600.0).contains(&count) {
        return Some("Use a positive amount, 0–100% a year and 1–600 months.".into());
    }
    let r = annual / 12.;
    let too_large = "The result is too large to show accurately.";
    let answer = match &m[1] {
        "emi" => {
            let monthly = if r == 0. {
                p / count
            } else {
                p * r / -(-count * r.ln_1p()).exp_m1()
            };
            let total = monthly * count;
            if total > 1e13 {
                return Some(too_large.into());
            }
            format!(
                "Estimated monthly EMI ₹{} · Interest ₹{} · Total ₹{} before fees",
                fmt(monthly),
                fmt(total - p),
                fmt(total)
            )
        }
        "sip" => {
            let invested = p * count;
            let value = if r == 0. {
                invested
            } else {
                p * (1. + r) * (count * r.ln_1p()).exp_m1() / r
            };
            if value > 1e13 {
                return Some(too_large.into());
            }
            format!(
                "Estimated SIP ₹{} · Invested ₹{} · Gain ₹{} · Start of month, returns vary",
                fmt(value),
                fmt(invested),
                fmt(value - invested)
            )
        }
        _ => {
            let total = p * (1. + annual).powf(count / 12.);
            if total > 1e13 {
                return Some(too_large.into());
            }
            format!(
                "Annual compounding · Interest ₹{} · Total ₹{}",
                fmt(total - p),
                fmt(total)
            )
        }
    };
    Some(answer)
}

fn health(q: &str) -> Option<String> {
    if let Some(m)=pattern!(r"^(bmi|bmr) (?:(male|female|man|woman) )?height ([0-9]{1,3}(?:\.[0-9]{1,2})?) *(cm|m)? weight ([0-9]{1,3}(?:\.[0-9]{1,2})?)(?: *kg)?(?: age ([0-9]{1,3}))?(?: (male|female|man|woman))?$").captures(q) {
        let cm=amount(&m[3])?*if m.get(4).map(|x|x.as_str())==Some("m"){100.}else{1.};
        let kg=amount(&m[5])?;
        if &m[1]=="bmi" {
            if [2,6,7].into_iter().any(|i|m.get(i).is_some()){return None;}
            return Some(if (30.0..=300.).contains(&cm) && kg>0. {format!("BMI {} kg/m²",fmt(kg*10000./(cm*cm)))}else{"Check height in cm and weight in kg.".into()});
        }
        let age=amount(m.get(6)?.as_str())?;
        if m.get(2).is_some()==m.get(7).is_some() || !(19.0..=78.).contains(&age) || !(80.0..=260.).contains(&cm) || kg<=0. {
            return Some("Use one sex, height in cm, weight in kg and an age from 19 to 78.".into());
        }
        let sex=m.get(2).or_else(||m.get(7))?.as_str();
        let kcal=10.*kg+6.25*cm-5.*age+if matches!(sex,"male"|"man"){5.}else{-161.};
        return Some(if kcal>0. {format!("Estimated resting energy ≈ {} kcal/day",kcal.round())}else{"Check height, weight and age.".into()});
    }
    if let Some(m)=pattern!(r"^pace(?: for)? ([0-9]{1,3}(?:\.[0-9]{1,2})?) *(km|kilomet(?:er|re)s?|mi|miles?) in ([0-9]{1,4}(?:\.[0-9]{1,2})?) *(minutes?|mins?|hours?|hrs?|seconds?|secs?)$").captures(q) {
        let (dist,duration)=(amount(&m[1])?,amount(&m[3])?);
        if dist<=0. || duration<=0. {return Some("Use a positive time and distance.".into());}
        let scale=if m[4].starts_with('h') {3600.} else if m[4].starts_with('m'){60.}else{1.};
        let seconds=(duration*scale/dist).round() as u64;
        if seconds==0 {return Some("Pace is below one second per unit.".into());}
        return Some(format!("{}:{:02} min/{}",seconds/60, seconds%60,if m[2].starts_with("mi"){"mile"}else{"km"}));
    }
    let m=pattern!(r"^(?:daily )?water (?:intake(?: target)?|target|goal)(?: for)?(?: (male|female|man|woman))?(?: (?:weight )?[0-9]{1,3}(?:\.[0-9]{1,2})?(?: *kg)?)?$").captures(q)?;
    let range = match m.get(1).map(|v| v.as_str()) {
        Some("male" | "man") => "2.5 L",
        Some("woman" | "female") => "2 L",
        _ => "2 L for women, 2.5 L for men",
    };
    Some(format!(
        "Adult reference at moderate activity and temperature · {range} daily including food and drinks. Individual needs vary."
    ))
}

fn spell(q: &str) -> Option<String> {
    let (text, morse) = if let Some(m) =
        pattern!(r"^spell ([a-z ]{1,48}) (phonetically|in morse(?: code)?)$").captures(q)
    {
        (m.get(1)?.as_str(), m[2].contains("morse"))
    } else {
        let m = pattern!(r"^(phonetic|morse(?: code)?)(?: for)? ([a-z ]{1,48})$").captures(q)?;
        (m.get(2)?.as_str(), m[1].contains("morse"))
    };
    let symbols = if morse {
        ".- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. --.- .-. ... - ..- ...- .-- -..- -.-- --.."
    } else {
        "Alfa Bravo Charlie Delta Echo Foxtrot Golf Hotel India Juliett Kilo Lima Mike November Oscar Papa Quebec Romeo Sierra Tango Uniform Victor Whiskey X-ray Yankee Zulu"
    };
    let alphabet: Vec<_> = symbols.split(' ').collect();
    Some(
        text.bytes()
            .map(|b| {
                if b == b' ' {
                    "/"
                } else {
                    alphabet[(b - b'a') as usize]
                }
            })
            .collect::<Vec<_>>()
            .join(" "),
    )
}

pub fn evaluate(input: &str) -> Option<String> {
    if input.chars().count() > 256 {
        return None;
    }
    let raw = normalized(input);
    if let Some(answer) = crate::plans::parse(&raw) {
        return Some(answer.answer());
    }
    let raw = raw.trim_end_matches(['?', '!', '.', '।']);
    let raw = pattern!(r"^(?:what(?: is|'s) |calculate |compute |how much is |tell me )")
        .replace(raw, "");
    let simple = ungroup(&digits(&raw).replace('₹', "").replace("rs. ", ""))?;
    let expanded = expand(&simple);
    let q = expanded.as_str();
    if simple != q
        && let Some(m) = pattern!(r"^([0-9]+(?:\.[0-9]+)?)(?: rupees?| inr)?$").captures(q)
    {
        return Some(format!("{simple} = {}", &m[1]));
    }
    if q.starts_with("spell ") || q.starts_with("morse ") || q.starts_with("phonetic ") {
        return spell(q);
    }
    if q.starts_with("emi ") || q.starts_with("sip ") || q.starts_with("compound interest ") {
        return projection(q);
    }
    if let Some(result) = health(q) {
        return Some(result);
    }
    if let Some(m)=pattern!(r"^(?:split|divide) (?:inr )?([0-9]{1,14}(?:\.[0-9]{1,2})?)(?: rupees?| inr)? (?:among|between|by|into|/) ([0-9]{1,6})(?: people| friends| ways| persons)?(?: with (?:a )?([0-9]{1,3}(?:\.[0-9]{1,2})?) *(?:%|percent) tip)?$").captures(q) {
        let n=amount(&m[2])?;
        if n==0. {return Some("Cannot divide by zero.".into());}
        let rate=m.get(3).and_then(|x|amount(x.as_str())).unwrap_or(0.);
        let total=amount(&m[1])?*(1.+rate/100.);
        let tip=if m.get(3).is_some(){format!("Including {}% tip, ",fmt(rate))}else{String::new()};
        return Some(format!("{tip}₹{} split {n} ways is ₹{} each",fmt(total),fmt(total/n)));
    }
    if let Some(m)=pattern!(r"^(?:add )?([0-9]{1,14}(?:\.[0-9]{1,9})?) *(?:%|percent) *(gst (?:to|on|for)|off(?: on| of| from)?|of) ([0-9]{1,14}(?:\.[0-9]{1,9})?)(?: rupees?| inr)?$").captures(q) {
        let (pct,base)=(amount(&m[1])?,amount(&m[3])?);
        let fraction=pct*base/100.;
        return Some(if m[2].starts_with("gst") {
            format!("{} + {}% GST ({}) = ₹{}",fmt(base),fmt(pct),fmt(fraction),fmt(base+fraction))
        } else if m[2].starts_with("off") {
            if pct>100. {return Some("Use a discount from 0 to 100%.".into());}
            format!("{}% off {} saves ₹{} → Final ₹{}",fmt(pct),fmt(base),fmt(fraction),fmt(base-fraction))
        } else {format!("{}% of {} is {}",fmt(pct),fmt(base),fmt(fraction))});
    }
    if let Some(result) = conversion(q) {
        return Some(result);
    }
    let m=pattern!(r"^(-?[0-9]{1,14}(?:\.[0-9]{1,9})?) *(plus|minus|times|multiplied by|divided by|[+×÷x*/-]) *(-?[0-9]{1,14}(?:\.[0-9]{1,9})?)$").captures(q)?;
    let (a, b) = (m[1].parse::<f64>().ok()?, m[3].parse::<f64>().ok()?);
    let (symbol, result) = match &m[2] {
        "+" | "plus" => ("+", a + b),
        "-" | "minus" => ("-", a - b),
        "times" | "multiplied by" | "x" | "*" | "×" => ("×", a * b),
        _ if b == 0. => return Some("Cannot divide by zero.".into()),
        _ => ("÷", a / b),
    };
    Some(format!("{} {symbol} {} = {}", fmt(a), fmt(b), fmt(result)))
}

fn paise(raw: &str) -> Option<u64> {
    let (whole, fraction) = raw.split_once('.').unwrap_or((raw, ""));
    let fraction = if fraction.is_empty() {
        0
    } else {
        fraction.parse::<u64>().ok()? * if fraction.len() == 1 { 10 } else { 1 }
    };
    whole
        .parse::<u64>()
        .ok()?
        .checked_mul(100)?
        .checked_add(fraction)
}
pub fn prices(text: &str) -> Option<String> {
    let clean = digits(text);
    let m=pattern!(r"^(?:compare(?: prices)? |तुलना करो |তুলনা করো )?(online|ऑनलाइन|অনলাইন) ₹? *([0-9]{1,8}(?:\.[0-9]{1,2})?)(?: (?:plus|और|ও|\+))? (?:delivery|shipping|डिलीवरी|ডেলিভারি) ₹? *([0-9]{1,8}(?:\.[0-9]{1,2})?)(?: (?:vs|versus|and|और|ও|से))? (?:local|local shop|shop|दुकान|দোকান) ₹? *([0-9]{1,8}(?:\.[0-9]{1,2})?)$").captures(&clean)?;
    let delivered = paise(&m[2])?.checked_add(paise(&m[3])?)?;
    let local = paise(&m[4])?;
    let delta = local.abs_diff(delivered);
    let cash = |n: u64| {
        if n.is_multiple_of(100) {
            format!("₹{}", n / 100)
        } else {
            format!("₹{}.{:02}", n / 100, n % 100)
        }
    };
    let (a, b, d) = (cash(delivered), cash(local), cash(delta));
    Some(match &m[1] {
        "ऑनलाइन" => format!(
            "डिलीवरी सहित {a}, दुकान में {b}। {}",
            if delta == 0 {
                "दोनों बराबर हैं।".into()
            } else if local < delivered {
                format!("दुकान में {d} कम।")
            } else {
                format!("ऑनलाइन {d} कम।")
            }
        ),
        "অনলাইন" => format!(
            "ডেলিভারি সহ {a}, দোকানে {b}। {}",
            if delta == 0 {
                "দুটোই সমান।".into()
            } else if local < delivered {
                format!("দোকানে {d} কম।")
            } else {
                format!("অনলাইনে {d} কম।")
            }
        ),
        _ => format!(
            "Delivered {a}, local shop {b}. {}",
            if delta == 0 {
                "Same price.".into()
            } else if local < delivered {
                format!("Save {d} at the shop.")
            } else {
                format!("Save {d} online.")
            }
        ),
    })
}
