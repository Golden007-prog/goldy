use super::*;
use assistant::catalog as data;

/// Return public catalog entries only, never private session state or credentials.
pub fn search(collection: &str, query: &str) -> Result<Value, &'static str> {
    if query.len() > 256 {
        return Err("Query too long.");
    }
    let mut array = match collection {
        "languages" => json!(data::languages()),
        "voices" => json!(data::voices()),
        "routines" => json!(data::routines()),
        "apps" => json!(data::apps()),
        "topics" => json!(data::topics()),
        "lessons" => json!(data::lessons()),
        _ => return Err("Unknown collection."),
    };
    let needle = query.trim().to_lowercase();
    if let Some(items) = array.as_array_mut() {
        items.retain(|row| needle.is_empty() || row.to_string().to_lowercase().contains(&needle));
    }
    Ok(array)
}

#[cfg(test)]
mod tests {
    #[test]
    fn catalog_sizes_match_the_mobile_project() {
        for (key, count) in [
            ("languages", 232),
            ("voices", 260),
            ("topics", 840),
            ("routines", 420),
        ] {
            assert_eq!(
                super::search(key, "").unwrap().as_array().unwrap().len(),
                count
            );
        }
        assert!(super::search("sessions", "").is_err());
    }
}
