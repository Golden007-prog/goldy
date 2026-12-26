# Conversation practice

Android shows this card under Voice → Tools for a signed-in user with voice matching enabled. It stays hidden if the relay is unavailable. A normal GET checks configuration and account status only. Each explicit Send starts with an on-device speaker check. A session lasts at most one minute or eight turns. Only the chosen clips leave the recorder. The relay plays back the agent's audio after checking both transcripts and ignores any command-like output. No phone number, contact, voice clone or outgoing call is used.

## Hosted setup

Goldy uses a single user-first voice agent with no phone number, tools, outbound calls or WhatsApp handoff. For a guided session the Android client sends only a built-in routine number in X-Goldy-Routine. The relay rejects out-of-range values, then uses the same server-side activity table as goal-practice to supply the topic. The optional card remains hidden for an unverified speaker or unavailable service. The text-based practice partner is independent.

The deployed package includes goal-practice/routines.ts as routines.ts with the import path adjusted to match. For a repository deployment keep the relative import and include the catalog in the function bundle.

## Before enabling

1. In the [Voice Agents workspace](https://docs.sarvam.ai/voice-agents/deploy/deploy-with-code), commit a dedicated practice agent. Use a user-first conversation without an opening announcement. Require short spoken replies under 15 seconds, in the speaker’s language. Turn off tools, webhooks, transfers, campaigns, payments and external account actions on the agent itself. Review provider recording and transcript retention before activation. The relay stops on a tool event, but cannot revoke a remote side effect.
2. Set the relay's server-side configuration. These identifiers are all required. Keep the agent key in the secrets manager only. Do not use a mobile app key.

| Name | Value |
| --- | --- |
| `SARVAM_VOICE_AGENT_ORG_ID` | Organization identifier |
| `SARVAM_VOICE_AGENT_WORKSPACE_ID` | Workspace identifier |
| `SARVAM_VOICE_AGENT_APP_ID` | Dedicated agent identifier |
| `SARVAM_VOICE_AGENT_VERSION` | Tested, committed positive version number |
| `SARVAM_VOICE_AGENT_API_KEY` | Voice Agents key authorized for that workspace |

3. Confirm the existing quota RPC enforces the account budget and returns `live_api` mode for approved sessions. The relay reserves 2,400 estimated tokens per session. This is an application allowance. Check the provider’s separate usage limits and charges. A disposable random identifier links turns within the session.
4. Always verify the bearer against Supabase Auth in the function before opening a socket. The deployment uses in-function account verification for authenticated, non-anonymous users. Test on staging with an authenticated Android client and a non-sensitive sentence before exposing the configuration to production. Verify two turns, Stop, loss of focus, a rejected voice, quota denial, disconnection and one-minute expiry. A missing service may stay hidden for five minutes after configuration.

## Verification

Run `deno test --no-lock --cached-only --node-modules-dir=none supabase/functions/voice-practice/index_test.ts` from the repository root. The tests simulate both sides of the WebSocket. They make no paid requests. The provider wire format is based on [Sarvam's WebSocket integration](https://docs.sarvam.ai/voice-agents/deploy/deploy-with-code#websocket-integration) and [the official SDK version 0.0.42](https://www.npmjs.com/package/@sarvam/voice-agents-sdk/v/0.0.42). Recheck the SDK contract when upgrading.
