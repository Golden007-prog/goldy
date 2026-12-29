// Read-only deployment preflight. This never opens an OAuth flow, submits an
// account, accesses the service role, or prints the project's app key.
const project = "https://rxtwlaxkkmbhjfrldchi.supabase.co";
const config = new URL(
  "../shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/network/SarvamSupabaseRepository.kt",
  import.meta.url,
);

export async function googleSettings(
  source: string,
  request: typeof fetch = fetch,
): Promise<{ google: boolean; signup: boolean }> {
  const url = source.match(/^\s*const val SUPABASE_URL\s*=\s*"([^"]+)"/m)?.[1];
  const key = source.match(/^\s*const val SUPABASE_PUBLISHABLE_KEY\s*=\s*"(sb_publishable_[A-Za-z0-9_-]+)"/m)?.[1];
  if (url !== project || !key) throw new Error("Unexpected project or missing public app key.");
  const response = await request(project + "/auth/v1/settings", {
    method: "GET",
    headers: { apikey: key, Accept: "application/json" },
    redirect: "error",
    signal: AbortSignal.timeout(10_000),
  });
  if (response.status !== 200) throw new Error("Auth settings unavailable.");
  const settings = await response.json();
  if (typeof settings?.external?.google !== "boolean" || typeof settings?.disable_signup !== "boolean") {
    throw new Error("Incomplete Auth settings.");
  }
  return { google: settings.external.google, signup: !settings.disable_signup };
}

if (import.meta.main) {
  try {
    const result = await googleSettings(await Deno.readTextFile(config));
    console.log(JSON.stringify(result));
    if (!result.google || !result.signup) Deno.exitCode = 1;
  } catch {
    console.error("Cannot confirm Google sign-in availability. Check the public client configuration and the network.");
    Deno.exitCode = 1;
  }
}
