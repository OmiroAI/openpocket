# Can Open Pocket connect to a personal Muse from one phone?

Investigated on 2026-12-01. Android can create a stable gadget identifier locally. The missing step is a user-approved grant that binds that identifier to the user's existing Muse. We found a working design for internet communication **after** enrollment, but no supported internet-only enrollment flow for a third-party Android app. With a nearby Linux computer for initial Bluetooth setup, a standalone Android companion successfully obtained its own grant and exchanged messages after the computer disconnected.

## What the signed-in app offered

On a stock Pixel 7 Pro with Muse for Android 18.0.0.14.161, **Settings → Devices** listed the current phone, a community-device switch and **Add a device**. We opened discovery both with and without developer mode. With Nearby devices permission alone, Muse requested location access as well. With both permissions and developer mode enabled, Android recorded a Bluetooth scan by Muse. The sheet ended at **No devices found**, with a rescan button and instructions to put a device into pairing mode. It offered no browser approval, QR scan or manual code entry. We restored the developer setting and removed both test permissions.

This initial run reached discovery only. No gadget was present, no account grant was issued, and no chat message was sent. Stock app diagnostics exposed no request paths for the SDK operations below. We have no authenticated HTTP trace of grant issuance. The visible scan proves how this version started discovery, not that every Muse account or future version must use Bluetooth.

## What the signed-in browser offered

On the same phone, Chrome had a separate sign-in. After logging in, we opened **More → Settings → Devices** on the Muse website. The panel offered a back button and a row for the existing phone. Selecting the row showed its platform and last-seen time. Neither the list nor the detail panel offered **Add**, a pairing code or an authorization link. This observation covers the mobile web layout on the test account.

The Gadgets portal displayed an agreement checkbox and **Generate token**. Its explanation directed the owner to use that token when pairing a gadget in the Muse app. Using Chrome's network inspector during a normal page reload, we observed successful HTTPS requests on `gadgets.muse.ai`, including `GET /settings/sdk-tokens`, `GET /api/auth/session` and `GET /api/sdk-tokens`. These were portal navigation, session lookup and token listing. We inspected method, origin, route and status only. During that inspection we recorded no response bodies or credential-issuance traffic. We subsequently generated the personal maker token through the portal on the phone for the live pairing test.

## What crosses each boundary

These are findings from Meta's published gadget implementation. The gadget code starts receiving account credentials at step 3. It does not show how Meta's signed-in client obtains them.

| Step | Channel and authorization | What it establishes |
| --- | --- | --- |
| 1. Create an identity | Local random identifier persisted by the gadget. The maker obtains a personal SDK token in the Gadgets portal. | The identifier names the installation. The SDK token identifies the maker's integration. Neither alone grants access to a personal Muse. |
| 2. Confirm the gadget | In the official app the owner selects the nearby device. Over BLE GATT, pairing v5 establishes an encrypted session using ephemeral P-256 keys, HKDF and AES-GCM. The gadget supplies its SDK token inside the confirmed session. | The app and gadget have a protected setup channel. Community mode relies on app confirmation and provides no manufacturer attestation. |
| 3. Hand over the account grant | The app sends the encrypted `provision_v2` command containing distinct device access and refresh tokens, account information and service routing information. | This is the first point at which the gadget obtains authority to access that user's Muse. The protocol's “token-only” option skips Wi-Fi setup. It still needs the grant. |
| 4. Verify the grant and discover the VM | The gadget calls `GET /fetch_vms` on the allowed HTTPS API origin, normally `https://api.muse.ai`, using the device access token. | The response identifies the user's available virtual machines and supplies a separate VM bearer. The Linux SDK verifies a usable VM, commits the pairing and acknowledges with `auth_ok` on the setup channel. |
| 5. Register capabilities and send text | The client opens an authenticated WSS connection to the approved Noise host at `/v1/noise` for the selected VM, then establishes Noise XX. Inside that tunnel, `/api/gadget/control` carries `link.register` and `POST /chat/stream` carries the text. | This registration describes an already authorized gadget to the VM. The SDK can address the main chat or a specific side chat. An acknowledgement alone does not establish that the assistant processed the text. |
| 6. Refresh access | `POST /device_token/refresh` on the HTTPS API uses the device refresh credential and device identifier, with the SDK token when configured. | Refresh rotates an existing grant. The SDK treats a rejected refresh as requiring another pairing. |

The pairing cryptography can run over an in-memory transport. Bluetooth also supplies proximity and the discovery interface on which the current consent flow relies. Replacing that transport would require Muse to accept and authorize the new channel. Generating a key or opening a browser on the phone supplies neither consent nor credentials. [Identity](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/linux/src/musegadget/identity.py) · [Pairing v5](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/linux/src/musegadget/pairing.py) · [Setup messages](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/protocols/README.md) · [Pair verification](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/linux/src/musegadget/pair.py) · [Device API](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/linux/src/musegadget/muse_api.py) · [VM client](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/linux/src/musegadget/link_client.py)

## Browser, links and other authorization candidates

| Candidate | Evidence and remaining limit |
| --- | --- |
| Muse website and Gadgets portal | The public Muse site offers account sign-in. The Gadgets portal manages maker SDK tokens. Its linked web flasher uses Web Serial to load firmware and send the maker token to a board, then directs the owner to pair with the Muse app. Neither public surface documents a browser consent grant for Open Pocket. [Muse](https://muse.ai/) · [SDK token portal](https://gadgets.muse.ai/settings/sdk-tokens) · [Web flasher](https://facebookincubator.github.io/muse-gadget-sdk/) |
| Native OAuth, device code, QR or app link | We found no published gadget client registration, scope, verification URL or Android callback contract for a third-party app. The installed Muse app handles Muse web links and a Meta sign-in callback. Those intent filters establish where Android sends a link. They do not establish a flow that returns a device grant to its caller. |
| Connector OAuth | The developer portal asks the connector author for a reachable API or MCP endpoint and its authentication details. This lets Muse call the connector's service. We found no reciprocal personal-chat grant that a standalone phone can obtain by submitting a connector. [Connector platform](https://platform.muse.ai/docs) |
| Muse Code browser login | Meta documents browser sign-in for its coding client and API keys for its model service. Neither interface documents third-party access to the user's existing personal Muse conversation. [Muse Code authentication](https://dev.meta.ai/docs/muse-code/auth) |
| Android sharing | Android resolved the public `ACTION_SEND` intent for `text/plain` to the installed Muse app. This is a candidate for a user-initiated handoff. The resolver check did not verify delivery, automatic background sending or gadget enrollment. |

We also requested the standard root OAuth authorization-server and OpenID Connect discovery documents from `muse.ai`, `api.muse.ai`, `gadgets.muse.ai` and `platform.muse.ai` over HTTPS. All eight anonymous GETs returned 404. This rules out discovery at those specific URLs. Meta could use a different issuer or offer an integration to approved partners.

### Using a desktop once during setup

We also opened the signed-in website's Devices panel with a desktop Chrome user agent and a 1440 × 900 viewport on the test phone. We found no add or pair action. This exercised the desktop web layout without testing a physical desktop radio. A regular Chrome page can initiate connections to BLE peripherals. The Muse phone app is already the initiator and looks for a gadget advertising a GATT service. Web Bluetooth does not expose that peripheral role to the page. [Chrome Web Bluetooth capabilities](https://developer.chrome.com/docs/capabilities/bluetooth/)

A one-time native desktop helper can support enrollment when a nearby computer is available. The Android companion creates its identity and holds the pairing keys. The helper would advertise for that identity and relay encrypted pairing messages over an authenticated local connection to Open Pocket. The user would approve the gadget in the official Muse phone app. The companion retains its own grant and uses the internet after the helper exits. An upstream contributor reports successful enrollment and chat with an iPhone, a Mac relay and Linux targets. [Contributor's relay design and live results](https://github.com/facebookincubator/muse-gadget-sdk/pull/64)

**Linux-to-Android discovery passed on hardware.** On an idle Intel Bluetooth controller, a temporary Linux process advertised the SDK's setup service UUID, unpaired flag and a fresh gadget name. On the Pixel 7 Pro, the signed-in Muse app found the exact generated name in **Add a device**. This establishes that Muse recognized the Linux advertisement. Discovery alone exercises neither the credential exchange nor delivery. The end-to-end acceptance test is a synthetic message delivered to the intended Muse after the desktop has disconnected.

**One-time Linux pairing and independent Android delivery subsequently passed.** A separate Android companion generated the identity, held the SDK token and handled pairing. An ADB-authorized Linux helper advertised the identity and forwarded Bluetooth frames to the companion. In the official Muse app on that same phone, the owner flow accepted the community gadget and the current network connection. The companion verified the device grant with Muse and saved it using Android Keystore protection. After the Linux relay exited and its ADB forward was removed, the companion sent a synthetic text directly over the internet and received the expected reply. A standalone app upgrade kept the pairing and received a second, independently marked reply. This establishes the one-time desktop option on Linux. Internet-only initial enrollment remains unverified.

The first attempt stalled while selecting a network. Android reported that the companion process had frozen while the official Muse app was in front. A user-initiated foreground service kept the subsequent pairing attempt active through the app switch. The desktop did not receive account credentials. No recordings were used.

## What the community implementations establish

- **tryAGI/Muse** implements the encrypted network client and a transport-independent pairing endpoint. Its authors report HTTP 401 when trying VM discovery with only an SDK token. They explicitly leave account bootstrap unverified. Their later design retains official app approval and a temporary Apple Bluetooth relay. [SDK and live status](https://github.com/tryAGI/Muse/blob/8f2ab9e0637c7a5eee52ed6e8adedd0a73c672b7/README.md) · [Enrollment design](https://github.com/tryAGI/Muse/blob/8f2ab9e0637c7a5eee52ed6e8adedd0a73c672b7/ENROLLMENT.md)
- **portal-muse** shows that a Kotlin gadget client can run on stock Android-based hardware. Its user pairs the Portal with the Muse phone app over Bluetooth. **hey-muse** similarly uses the Echo's own radio. Its author reports pairing from an iPhone. These demonstrate two-device enrollment and subsequent network operation. [Portal architecture](https://github.com/wobsoriano/portal-muse/blob/07418566feb806f717875a534a61d37af8eacd57/README.md) · [Echo setup and test scope](https://github.com/wobsoriano/hey-muse/blob/1b574cca0a49cb4aa36a69600663434fd2d313fa/README.md)

## Reproducible checks

We ran the SDK's `identity.load_or_create` against two empty temporary directories. Reopening the first directory returned the same device identifier. The second got a different identifier. Neither initial generation nor reload produced a pairing record. This experiment required no radio, network or user account.

In a clean checkout of Meta's SDK at `14aa2e13e94944892bc989ac9f9499643220455a`, run the following from `linux/`. The first group passed 104 tests. The second passed 88. Fixtures exercise identity, encrypted handoff, grant validation and refresh, and the VM client. Fixtures supply their own credentials and peers, so these results establish local protocol behavior only.

```sh
uv run --isolated --extra test pytest -q tests/test_identity.py tests/test_pairing.py tests/test_ble_setup.py tests/test_pair.py tests/test_muse_api.py
uv run --isolated --extra test pytest -q tests/test_link_client.py
```

## Terms and conditions for a proof of concept

Meta licenses the SDK source under Apache 2.0. Its separate token terms limit use to personal, noncommercial activity and restrict sharing, embedding and public distribution. A token can link up to 50 devices. An app-store build cannot ship a common embedded maker token under these terms. Asking users to supply their own token still leaves the technical enrollment step and distribution eligibility to establish. [SDK license](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/LICENSE) · [Gadget SDK token terms](https://gadgets.muse.ai/sdk-terms)

The Android app warns that a paired community device gets full agent access. For a transcript sender, a narrowly scoped, revocable permission would be preferable. Any future client should advertise only the capabilities it uses, store credentials under Android Keystore protection, validate the service origin, and rotate the access and refresh tokens together. Account cookies, an existing gadget's credentials and raw network captures do not belong in Open Pocket.

The evidence that would change this decision is a provider-supported flow where the user approves a **fresh** phone-local identity and Open Pocket receives its own revocable grant. Validate it with Bluetooth off and only the test phone present. Then verify VM discovery, delivery of one uniquely marked synthetic message to the intended chat, access after restart and refresh, and rejection after revocation. The Linux-assisted test supplies a baseline for that comparison.
