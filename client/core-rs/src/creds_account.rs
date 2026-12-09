use anyhow::{bail, Context, Result};
use base64::Engine;
use serde_json::Value;
use std::io::Write;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::OnceLock;
use std::time::Duration;
use tokio::sync::{broadcast, Mutex};
use tokio::time;

use super::{
    clean_turn_url, json_f64, json_str, Credentials, MAX_RUNTIME_WORKERS, WORKERS_PER_GROUP,
};

pub const ACCOUNT_DEFAULT_WORKERS_PER_HASH: usize = 8;
const ACCOUNT_MAX_WORKERS_PER_HASH: usize = 10;
const ACCOUNT_AUTH_TIMEOUT: Duration = Duration::from_secs(360);

static GROUP_WORKER_LIMIT: AtomicUsize = AtomicUsize::new(WORKERS_PER_GROUP);
static ACCOUNT_AUTH_GATE: Mutex<()> = Mutex::const_new(());
static TURN_CREDS: OnceLock<broadcast::Sender<String>> = OnceLock::new();

fn turn_creds_channel() -> &'static broadcast::Sender<String> {
    TURN_CREDS.get_or_init(|| broadcast::channel(8).0)
}

pub fn apply_account_plan(per_hash: usize, hash_count: usize, requested: usize) -> usize {
    let per_hash = match per_hash {
        0 => ACCOUNT_DEFAULT_WORKERS_PER_HASH,
        value => value.min(ACCOUNT_MAX_WORKERS_PER_HASH),
    };
    GROUP_WORKER_LIMIT.store(per_hash, Ordering::Relaxed);
    let total = per_hash * hash_count;
    let total = if requested > 0 { total.min(requested) } else { total };
    total.clamp(1, MAX_RUNTIME_WORKERS)
}

pub fn group_worker_limit() -> usize {
    GROUP_WORKER_LIMIT.load(Ordering::Relaxed)
}

pub fn push_turn_creds_result(result: &str) {
    let _ = turn_creds_channel().send(result.to_string());
}

pub(super) async fn get_vk_creds_via_account(hash: &str) -> Result<Credentials> {
    let _gate = ACCOUNT_AUTH_GATE.lock().await;
    let mut rx = turn_creds_channel().subscribe();
    println!("VK_AUTH_REQUIRED|{hash}");
    let _ = std::io::stdout().flush();

    time::timeout(ACCOUNT_AUTH_TIMEOUT, wait_for_creds(&mut rx, hash))
        .await
        .context("аккаунт VK: таймаут получения кредов")?
}

async fn wait_for_creds(rx: &mut broadcast::Receiver<String>, hash: &str) -> Result<Credentials> {
    loop {
        let result = rx.recv().await.context("аккаунт VK: канал закрыт")?;
        if let Some(message) = result.strip_prefix("error:") {
            bail!("аккаунт VK: {message}");
        }
        let Some((link, payload)) = result.split_once('|') else {
            continue;
        };
        if link != hash {
            continue;
        }
        let creds = parse_account_creds(payload)?;
        println!("[ВК] Креды получены через аккаунт ✓");
        return Ok(creds);
    }
}

fn parse_account_creds(payload: &str) -> Result<Credentials> {
    let raw = base64::engine::general_purpose::STANDARD
        .decode(payload)
        .context("аккаунт VK: base64")?;
    let data: Value = serde_json::from_slice(&raw).context("аккаунт VK: JSON")?;
    let user = json_str(&data, &["username"])?;
    let pass = json_str(&data, &["credential"])?;
    let turn_urls: Vec<String> = data
        .get("urls")
        .and_then(Value::as_array)
        .map(|urls| {
            urls.iter()
                .filter_map(Value::as_str)
                .map(clean_turn_url)
                .filter(|url| !url.is_empty())
                .collect()
        })
        .unwrap_or_default();
    if user.is_empty() || pass.is_empty() || turn_urls.is_empty() {
        bail!("аккаунт VK: неполные креды");
    }
    Ok(Credentials {
        user,
        pass,
        turn_urls,
        lifetime_seconds: json_f64(&data, "lifetime").unwrap_or(0.0) as i64,
    })
}
