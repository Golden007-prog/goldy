# Google sign-in for the installed mobile app

Android Credential Manager sends a Google ID token and a new raw 32-byte nonce encoded as 64 hexadecimal characters to the existing `google_auth_session` action. Google signs the lowercase SHA-256 digest of that nonce. The router checks the signature, issuer, expiry, verified email, subject, web audience and nonce before Supabase exchanges the token. Supabase owns account identity. New users have no onboarding row yet. Returning users can load only their own row through their session and row-level security. No email address, domain or test-account list in this handler grants access.

The native release sources from 5.0.0 (96907dc) through 5.4.1 include both fields. The candidate rejects missing challenges, including requests omitting both nonce fields. Clients predating this contract must update. Never route around the checks with a raw email or implicit bearer-token link.

The hosted flow for iOS and Android fallback starts with the app's own PKCE verifier. Supabase redirects through the verified HTTPS callback. The portal can relay a single short-lived code to `goldensankalp://auth/callback` or a generic failure. Only the initiating app can complete the exchange using its private verifier. Older implicit callback links with access or refresh tokens are discarded. The separate offline Rust preview has no Internet permission and cannot sign in.

## Public availability check

Run from the full repository root after sourcing `build/cloud-env.sh`. The script reads only the existing app's configuration source and the public Supabase Auth settings endpoint. It prints two booleans. It never starts sign-in or reads credentials from an environment file.

```bash
DENO_TLS_CA_STORE=system deno run --cached-only --frozen --node-modules-dir=none \
  --allow-read=shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/network/SarvamSupabaseRepository.kt \
  --allow-net=rxtwlaxkkmbhjfrldchi.supabase.co:443 supabase/check_google_auth.ts
```

Both booleans must be true to permit new registrations. This cannot establish OAuth publication status, the actual redirect allow list, or a completed user session. Simulate the exchange with inert provider responses and verify the static redirect separately.

```bash
deno test --cached-only --frozen --node-modules-dir=none supabase/functions/skydive-router/google*_test.ts
node tools/check_offline_contracts.mjs
```

## Release requirements

1. In the existing Google Cloud project's Auth Platform, confirm the audience is External and the consent app is In production, with any applicable verification completed. A Testing app may admit only listed testers. Managed accounts can still be subject to administrator policy. Keep sign-in to openid, email and profile.
2. In that project, confirm the existing web client has `https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/callback` as an authorized redirect URI. The Android OAuth client must match package `in.goldenskaraoke.sankalp` and the SHA-1 of the original production signing certificate. Never register a new production key to work around configuration issues.
3. Enable Google and new signups in the existing Supabase project. Keep the web audience first and the approved Android client configured. Leave nonce checking enabled. The installed Android web audience and the router's configured `GCP_WEB_CLIENT_ID` must match. A missing audience fails closed. Keep provider credentials in Supabase Auth only. The router uses the built-in default publishable key with the original public anon key as a fallback. No service-role permissions are needed for Google sign-in.
4. Verify the exact Supabase Auth redirect URL `https://goldenskaraoke.in/auth/callback` is allowed. Do not use wildcard hosts. The portal must serve the callback directly with its no-store headers and script integrity policy. Verify Android App Links and the real iOS Team ID association. The custom URL scheme provides a handoff when the HTTPS link opens in a browser.
5. Use the existing release controls. Before replacing any edge function, compare the deployed router, support files and auth settings to the verified base. Preserve unrelated production changes. Test a new and a returning account in an approved isolated environment. Confirm the session survives restart, cancellation leaves prior account data unchanged and sign-out clears access. Do not publish the portal without every existing download.

References include [Supabase Google sign-in](https://supabase.com/docs/guides/auth/social-login/auth-google), [PKCE](https://supabase.com/docs/guides/auth/sessions/pkce-flow), [redirect URLs](https://supabase.com/docs/guides/auth/redirect-urls) and [function configuration](https://supabase.com/docs/guides/functions/secrets).
