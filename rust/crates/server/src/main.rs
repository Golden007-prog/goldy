#[tokio::main]
async fn main() -> std::io::Result<()> {
    let online = std::env::args().any(|a| a == "--existing-backend");
    let port = std::env::var("GOLDY_PORT")
        .ok()
        .and_then(|v| v.parse::<u16>().ok())
        .unwrap_or(3091);
    let listener = tokio::net::TcpListener::bind(("127.0.0.1", port)).await?;
    println!(
        "Goldy on http://{}  remote services {}",
        listener.local_addr()?,
        if online { "enabled" } else { "disabled" }
    );
    axum::serve(listener, goldy_server::router(online)).await
}
