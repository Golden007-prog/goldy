//! An explicit offline rehearsal from two already-existing PCM WAV files.
//! No profile serialization, command dispatch, transcription or provider client.
use goldy_voice as voice;
use std::io::Read;
use zeroize::Zeroizing;

fn input(path: &str, limit: u64) -> Result<Zeroizing<Vec<u8>>, String> {
    let file = std::fs::File::open(path).map_err(|_| "Cannot read the selected local WAV.")?;
    if !file
        .metadata()
        .is_ok_and(|meta| meta.is_file() && meta.len() <= limit)
    {
        return Err("Choose a short local WAV.".into());
    }
    let mut raw = Zeroizing::new(Vec::with_capacity(limit as usize + 1));
    file.take(limit + 1)
        .read_to_end(&mut raw)
        .map_err(|_| "Cannot read the selected local WAV.")?;
    if raw.len() as u64 > limit {
        return Err("Recording is too long.".into());
    }
    Ok(raw)
}

pub(super) fn check(paths: Vec<String>) -> Result<(), String> {
    if paths.len() != 3 || paths[0] != "--temporary-enrollment" {
        return Err(
            "Use check-voice --temporary-enrollment READING.wav CHECK.wav with your own samples."
                .into(),
        );
    }
    let mut encoder = goldy_inference::Encoder::new()?;
    let reading = input(&paths[1], 480_044)?;
    let mut test = input(&paths[2], 288_044)?;
    if reading == test {
        return Err("Use a separate check recording.".into());
    }
    let pcm = Zeroizing::new(voice::parse_wav(&reading).ok_or("Use 16 kHz mono PCM16 WAV.")?);
    drop(reading);
    let mut infer = |samples: &[f32]| encoder.encode(samples);
    let profile =
        voice::enroll(&pcm, &mut infer).ok_or("Use a clear reading of 8 to 15 seconds.")?;
    drop(pcm);
    let result = voice::rehearsal(
        &mut test,
        voice::TrialMode::Command {
            reject_overlap: true,
        },
        Some(&profile),
        &mut infer,
    );
    println!("{}", result.message());
    Ok(())
}
