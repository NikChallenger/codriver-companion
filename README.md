# CoDriver Companion

CoDriver Companion is an Android app that helps the CoDriver plugin for Obsidian connect a ChatGPT subscription. It hands the browser sign-in result back to CoDriver on the same device. It requires Android 14 or later.

## Why does ChatGPT Subscription on Android need a separate app?

CoDriver uses the browser-based sign-in flow that OpenAI documents for third-party applications. After you sign in, OpenAI redirects the browser to a callback on your phone. Obsidian on Android does not give plugins a way to receive the callback used by this flow, so CoDriver Companion receives it and passes the result to CoDriver. [OpenAI’s mobile sign-in documentation](https://developers.openai.com/siwc/native-mobile)

You need Companion when you first connect your ChatGPT account and whenever you reconnect it. Companion’s role is limited to the sign-in handoff. CoDriver exchanges the authorization code for tokens, stores the tokens in Obsidian’s secure storage, and sends chat requests directly to OpenAI. [Obsidian’s secret storage documentation](https://docs.obsidian.md/plugins/guides/secret-storage)

Installing Companion is optional. You can choose another provider in CoDriver if you prefer to use the plugin without a separate app.

## Why doesn’t CoDriver use device code sign-in?

OpenAI’s Sign in with ChatGPT Terms require apps to obtain tokens through a supported sign-in flow and follow the documentation that applies to their integration. OpenAI documents device code sign-in for Codex CLI. For open-source apps connecting to a user’s ChatGPT plan, OpenAI specifies browser sign-in with a local callback. Device code sign-in for Codex CLI is therefore not a supported substitute for CoDriver’s sign-in flow. [Sign in with ChatGPT Terms, §§1 and 2.1](https://openai.com/policies/sign-in-with-chatgpt-terms/), [Codex CLI authentication](https://learn.chatgpt.com/docs/auth#login-on-headless-devices), [Open-source app sign-in guide](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)

On Android, Companion receives the local callback and hands the sign-in result back to CoDriver.

## How it works

During pairing, you confirm the Companion fingerprint in CoDriver. CoDriver saves the verified installation key and uses it to secure each sign-in attempt.

```mermaid
sequenceDiagram
    participant C as CoDriver in Obsidian
    participant A as CoDriver Companion
    participant B as Android browser
    participant O as OpenAI

    C->>A: Start a sign-in attempt using the paired key
    A-->>C: Confirm readiness for this attempt
    C->>B: Open the sign-in page
    B->>O: Sign in and authorize access
    O-->>B: Redirect to the callback on the phone
    B->>A: Deliver the one-time sign-in result over loopback
    A-->>C: Notify CoDriver that the result is ready
    C->>A: Retrieve the result over authenticated loopback
    A-->>C: Return the result once and close the listener
    C->>O: Exchange the authorization code for tokens
    O-->>C: Return tokens
    Note over C: Store tokens in Obsidian's secure storage
    C->>O: Send chat requests directly
    O-->>C: Return responses
```

See the [build instructions](docs/BUILD.md) and the [protocol v2 specification](docs/PROTOCOL.md).
