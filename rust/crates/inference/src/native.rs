use crate::{MODEL_LICENSE, MODEL_NOTICE, MODEL_SHA256};
use goldy_voice::{DIM, Embedding, MAX_MODEL_SAMPLES};
use ort::{ep, logging::LogLevel, session::Session, tensor::TensorElementType, value::TensorRef};
use sha2::{Digest, Sha256};
use std::{
    path::PathBuf,
    sync::{Mutex, OnceLock},
};
use zeroize::Zeroize;

static MODEL: &[u8; 16_020_915] =
    include_bytes!("../../../../androidApp/src/main/assets/speaker/redimnet2_b2.onnx");
static SESSION: OnceLock<Result<Mutex<Session>, &'static str>> = OnceLock::new();

#[cfg(target_os = "android")]
fn library_path() -> Result<PathBuf, &'static str> {
    // The app's native library namespace supplies the ABI-matched CPU runtime.
    // Never load an arbitrary runtime from an Intent, user preferences or shared storage.
    Ok(PathBuf::from("libonnxruntime.so"))
}

#[cfg(not(target_os = "android"))]
mod desktop {
    use super::*;
    use std::{ffi::OsString, fs::File, io::Read};

    // Microsoft ONNX Runtime 1.23.2 native libraries from the same pinned
    // artifact as tools/replay-speakers.sh. Verify before executing any DSO code.
    fn expected_digest() -> Option<&'static str> {
        Some(match (std::env::consts::OS, std::env::consts::ARCH) {
            ("linux", "x86_64") => {
                "13ab8084954fa4a47c777880180b90810d6020f021441395712b48a75b74c68b"
            }
            ("linux", "aarch64") => {
                "648ffa64fbe027ae27139109410900cf776a030dec2dbbac51053318cc44c286"
            }
            ("macos", "x86_64") => {
                "004dfca29b6617b125b9415bc25c50b33a2d048d2c57c019b5356922bbc63b2a"
            }
            ("macos", "aarch64") => {
                "c3b657ab2e05fb17104e75d9f1a03f77440c999058a94852d82a513d8f731932"
            }
            ("windows", "x86_64") => {
                "a5779b3a47caa2e89d7c5bc920d26a6a3e17db902e0ed657aaf5e41ebf2872d3"
            }
            _ => return None,
        })
    }

    pub(super) fn checked_path(raw: Option<OsString>) -> Result<PathBuf, &'static str> {
        const PATH_ERROR: &str =
            "Set ORT_DYLIB_PATH to the absolute path of the trusted ONNX Runtime 1.23.2 library.";
        let expected = expected_digest().ok_or("No trusted runtime for this architecture.")?;
        let path = PathBuf::from(raw.ok_or(PATH_ERROR)?);
        if !path.is_absolute() || !path.is_file() {
            return Err(PATH_ERROR);
        }
        let path = path.canonicalize().map_err(|_| PATH_ERROR)?;
        let file = File::open(&path).map_err(|_| PATH_ERROR)?;
        let mut hash = Sha256::new();
        let mut data = file.take(64 * 1024 * 1024 + 1);
        let bytes = std::io::copy(&mut data, &mut hash).map_err(|_| PATH_ERROR)?;
        if bytes > 64 * 1024 * 1024 || format!("{:x}", hash.finalize()) != expected {
            return Err("The offline speaker runtime failed its integrity check.");
        }
        Ok(path)
    }
}

#[cfg(not(target_os = "android"))]
fn library_path() -> Result<PathBuf, &'static str> {
    desktop::checked_path(std::env::var_os("ORT_DYLIB_PATH"))
}

fn initialize() -> Result<(), &'static str> {
    let library = library_path()?;
    // Keep the original notice and redistribution terms with the embedded export.
    let notice_digest = MODEL_NOTICE
        .lines()
        .find_map(|s| s.strip_prefix("SHA-256 "));
    if notice_digest != Some(MODEL_SHA256)
        || !MODEL_LICENSE.contains("Permission is hereby granted")
        || format!("{:x}", Sha256::digest(MODEL)) != MODEL_SHA256
    {
        return Err("The speaker model failed its integrity check.");
    }
    let configured = ort::init_from(library)
        .map_err(|_| "Could not load ONNX Runtime 1.23.2.")?
        .with_name("Goldy")
        .with_telemetry(false)
        .commit();
    if !configured {
        return Err("The native inference environment is already owned by another component.");
    }
    Ok(())
}

/// A handle to the process's single CPU session. Open off the UI thread.
/// Inference is serialized across workers, including a cancelled worker that
/// has not finished a native call yet. No owner-specific state is shared.
pub struct Encoder {
    session: &'static Mutex<Session>,
}

impl Encoder {
    /// Desktop platforms require a pinned absolute ORT_DYLIB_PATH before first use.
    /// Initialization failures remain closed for this process.
    pub fn new() -> Result<Self, String> {
        let session = SESSION
            .get_or_init(Self::open)
            .as_ref()
            .map_err(|err| (*err).to_owned())?;
        Ok(Self { session })
    }

    fn open() -> Result<Mutex<Session>, &'static str> {
        initialize()?;
        let session =
            Self::create().map_err(|_| "Could not initialize the local speaker model.")?;
        let [input] = session.inputs() else {
            return Err("Unexpected speaker model input count.");
        };
        let [output] = session.outputs() else {
            return Err("Unexpected speaker model output count.");
        };
        if input.name() != "waveform"
            || input.dtype().tensor_type() != Some(TensorElementType::Float32)
            || output.dtype().tensor_type() != Some(TensorElementType::Float32)
            || !input
                .dtype()
                .tensor_shape()
                .is_some_and(|s| matches!(&s[..], [-1 | 1, -1]))
            || !output
                .dtype()
                .tensor_shape()
                .is_some_and(|s| matches!(&s[..], [-1 | 1, -1 | 192]))
        {
            return Err("The local speaker model has an unexpected tensor contract.");
        }
        Ok(Mutex::new(session))
    }

    fn create() -> ort::Result<Session> {
        Session::builder()?
            .with_log_level(LogLevel::Fatal)?
            .with_execution_providers([ep::CPU::default().with_arena_allocator(false).build()])?
            .with_intra_threads(2)?
            .with_inter_threads(1)?
            .with_intra_op_spinning(false)?
            .with_inter_op_spinning(false)?
            .with_memory_pattern(false)?
            .commit_from_memory(MODEL)
    }

    /// Accept one finite, peak-normalized waveform at 16 kHz. The caller owns
    /// and clears the borrowed input. Invalid model output is never a match.
    pub fn encode(&mut self, samples: &[f32]) -> Option<Embedding> {
        if !valid_waveform(samples) {
            return None;
        }
        let tensor = TensorRef::from_array_view(([1usize, samples.len()], samples)).ok()?;
        let mut session = self.session.lock().ok()?;
        let mut output = session.run(ort::inputs![tensor]).ok()?;
        if output.len() != 1 {
            return None;
        }
        let (shape, data) = output[0].try_extract_tensor_mut::<f32>().ok()?;
        let result = checked_embedding(&shape[..], data);
        data.zeroize();
        result
    }
}

fn valid_waveform(samples: &[f32]) -> bool {
    (4800..=MAX_MODEL_SAMPLES).contains(&samples.len())
        && samples.iter().all(|v| v.is_finite() && v.abs() <= 1.0)
        && samples.iter().any(|v| *v != 0.0)
}

fn checked_embedding(shape: &[i64], data: &[f32]) -> Option<Embedding> {
    if shape != [1, DIM as i64] || data.len() != DIM {
        return None;
    }
    let power = data.iter().map(|v| f64::from(*v).powi(2)).sum::<f64>();
    if !power.is_finite() || power < 1e-8 {
        return None;
    }
    data.try_into().ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn embedded_model_matches_the_licensed_android_export() {
        assert_eq!(format!("{:x}", Sha256::digest(MODEL)), MODEL_SHA256);
        assert!(crate::MODEL_NOTICE.contains(MODEL_SHA256));
        assert!(crate::MODEL_NOTICE.contains("Palabra.ai"));
        assert!(crate::MODEL_LICENSE.contains("Permission is hereby granted"));
        assert_eq!(ort::MINOR_VERSION, 23);
    }

    #[cfg(not(target_os = "android"))]
    #[test]
    fn absent_relative_and_mismatched_desktop_libraries_fail_before_loading() {
        assert!(desktop::checked_path(None).is_err());
        assert!(desktop::checked_path(Some("libonnxruntime.so".into())).is_err());
        let dir = std::path::Path::new(env!("CARGO_MANIFEST_DIR"));
        assert!(desktop::checked_path(Some(dir.as_os_str().into())).is_err());
        let wrong =
            desktop::checked_path(Some(dir.join("Cargo.toml").into_os_string())).unwrap_err();
        assert!(!wrong.contains("Cargo.toml"));
    }

    #[test]
    fn input_must_be_a_bounded_nonempty_finite_waveform() {
        assert!(!valid_waveform(&[]));
        assert!(!valid_waveform(&[0.0; 4800]));
        assert!(!valid_waveform(&[1.0; 4799]));
        assert!(valid_waveform(&[1.0; 4800]));
        assert!(valid_waveform(&vec![-1.0; MAX_MODEL_SAMPLES]));
        assert!(!valid_waveform(&vec![1.0; MAX_MODEL_SAMPLES + 1]));
        for invalid in [f32::NAN, f32::INFINITY, f32::NEG_INFINITY, 1.0001, -1.0001] {
            let mut input = vec![0.5; 5120];
            input[5119] = invalid;
            assert!(!valid_waveform(&input));
        }
    }

    #[test]
    fn reject_invalid_dimensions_missing_channels_and_invalid_values() {
        let mut output = [0.0; DIM];
        assert!(checked_embedding(&[1, 192], &output).is_none());
        output[3] = 0.25;
        assert_eq!(checked_embedding(&[1, 192], &output), Some(output));
        for dims in [&[192][..], &[1, 1, 192], &[2, 96], &[1, 191], &[-1, 192]] {
            assert!(checked_embedding(dims, &output).is_none());
        }
        assert!(checked_embedding(&[1, 192], &output[..191]).is_none());
        for invalid in [f32::NAN, f32::INFINITY, f32::NEG_INFINITY] {
            output[191] = invalid;
            assert!(checked_embedding(&[1, 192], &output).is_none());
        }
    }

    #[test]
    fn encoder_can_belong_to_a_dedicated_worker() {
        fn send<T: Send>() {}
        send::<Encoder>();
    }
}
