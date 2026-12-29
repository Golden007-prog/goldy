use super::*;

pub const MANUAL: &str = "Please handle payments, private codes and confirmations yourself.";

#[derive(Default, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Preferences {
    pub enabled: bool,
    pub high_contrast: bool,
    pub large: bool,
    pub reduce_motion: bool,
    pub text_only: bool,
    pub point_first: bool,
}

pub fn decision(text: &str) -> &'static str {
    if text.chars().count() > MAX_INPUT
        || text.trim().is_empty()
        || text
            .chars()
            .any(|c| c.is_control() && !matches!(c, '\n' | '\t'))
    {
        return "blocked";
    }
    match assistant::preflight(text) {
        Safety::Stop => "stop",
        Safety::Block => "blocked",
        Safety::Allow => "allow",
    }
}

fn paise(amount: &str) -> Option<u64> {
    let amount = amount.trim().trim_start_matches('₹').trim();
    let (whole, fraction) = amount.split_once('.').unwrap_or((amount, ""));
    if whole.is_empty()
        || whole.len() > 8
        || fraction.len() > 2
        || !whole
            .bytes()
            .chain(fraction.bytes())
            .all(|b| b.is_ascii_digit())
    {
        return None;
    }
    Some(whole.parse::<u64>().ok()? * 100 + format!("{fraction:0<2}").parse::<u64>().ok()?)
}

pub fn compare(online: &str, shipping: &str, shop: &str) -> Result<Value, &'static str> {
    let error = "Enter both prices and delivery in rupees.";
    let delivered =
        paise(online).filter(|v| *v > 0).ok_or(error)? + paise(shipping).ok_or(error)?;
    let local = paise(shop).filter(|v| *v > 0).ok_or(error)?;
    Ok(
        json!({"delivered_paise":delivered,"local_paise":local,"difference_paise":delivered.abs_diff(local),
        "better":if local==delivered {"equal"} else if local<delivered {"local"} else {"online"}}),
    )
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn prices_are_exact() {
        assert_eq!(
            compare("₹99.50", "10.25", "110").unwrap()["difference_paise"],
            25
        );
        assert!(compare("105", "-5", "95").is_err());
        assert!(compare("105", "", "90").is_err());
    }
}
