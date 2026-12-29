//! Streaming export for a spreadsheet. Do not export authenticated data,
//! account settings, or any input from a user's practice history.
use goldy_core::exercises::{self, GROUPS, TOTAL};
use std::io::{self, Write};

fn field(s: &str) -> String {
    // Keep future catalog edits from becoming executable spreadsheet formulas.
    let neutral = if s.trim_start().starts_with(['=', '+', '-', '@']) {
        "'"
    } else {
        ""
    };
    format!("\"{neutral}{}\"", s.replace('"', "\"\""))
}

pub(super) fn write_csv(mut out: impl Write) -> io::Result<()> {
    writeln!(
        out,
        "Task ID,Group,Format,Left card,Right card,Start,Choose,Activate,Create,Example local draft,Pause,Stop\r"
    )?;
    let mut steps = [
        "Hey Goldy, point to Search",
        "A little left",
        "Tap that",
        "Create draft",
    ]
    .map(str::to_owned);
    for id in 1..=TOTAL {
        steps[1] = if id % 2 == 0 {
            "The second one"
        } else {
            "A little left"
        }
        .to_owned();
        let f = exercises::play(id, &steps).ok_or_else(|| io::Error::other("Missing exercise"))?;
        if f.output.is_empty() || f.effects != 2 {
            return Err(io::Error::other("Draft replay failed"));
        }
        write!(out, "{id}")?;
        for val in [
            GROUPS[f.card.group],
            f.card.kind.as_str(),
            &f.card.left,
            &f.card.right,
            &steps[0],
            &steps[1],
            &steps[2],
            &steps[3],
            &f.output,
            "I’ll take over",
            "Goldy stop",
        ] {
            write!(out, ",{}", field(val))?;
        }
        writeln!(out, "\r")?;
    }
    out.flush()
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn escaped_fields_cannot_inject_formulas_or_extra_columns() {
        assert_eq!(field("1, \"two\""), "\"1, \"\"two\"\"\"");
        for prefix in ['=', '+', '-', '@'] {
            assert!(field(&format!("  {prefix}entry")).starts_with("\"'"));
        }
    }
}
