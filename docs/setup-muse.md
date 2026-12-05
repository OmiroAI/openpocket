# Connect your personal Muse

Direct pairing sends recordings to a dedicated Open Pocket side chat. The optional Linux bridge described below sends to the main conversation. The bridge runs on a Linux device paired with your Muse using Meta’s Gadget SDK. Other Open Pocket destinations work independently of the bridge.

1. On a Bluetooth-capable Linux machine, install Meta’s Linux SDK using its pairing guide. Obtain an SDK token for the gadget, turn on developer mode in Muse under **Settings → Devices**, and pair the gadget. Verify a synthetic message appears in your main chat using `musegadget send-user-msg "Open Pocket pairing check"`. [Linux Gadget SDK setup](https://github.com/facebookincubator/muse-gadget-sdk/tree/main/linux)
2. From the Open Pocket checkout on that machine, run the following as an account permitted to use the SDK socket. Keep this directory between restarts. Generate the bridge key only on first setup.

   ```sh
   umask 077
   state_dir="${XDG_STATE_HOME:-$HOME/.local/state}/open-pocket-muse"
   mkdir -p "$state_dir"
   export MUSE_RECEIPTS="$state_dir/receipts.sqlite3" MUSE_BRIDGE_KEY_FILE="$state_dir/bridge.key"
   test -s "$MUSE_BRIDGE_KEY_FILE" || openssl rand -hex 32 > "$MUSE_BRIDGE_KEY_FILE"
   cd backend
   uv run --locked uvicorn --factory openpocket_backend.muse:app --host 127.0.0.1 --port 8795
   ```

3. Point a private HTTPS reverse proxy accessible from the phone at the bridge's `POST /transcripts` route. In **Settings → Send transcripts → Muse**, enter the full URL and the dedicated bridge key. Keep the gadget SDK token on the Linux host.
4. Tap **Send test message** and check your existing Muse chat for “Open Pocket connection test.” Tap **Save** to use this destination for future jobs. You can change what Muse does with transcripts through its chat or the app’s optional agent instructions.

The bridge passes the transcript and recording metadata through the SDK service’s local message socket, the same interface used by `send-user-msg`. It acknowledges after the SDK accepts the message. A retry after a successful send uses the stored receipt. Only the recording ID, content digest and delivery state are stored on the bridge. If the SDK disconnects after submission and before acknowledgment, delivery pauses to avoid posting twice. Check the recording ID in Muse. With the bridge idle, mark that ID delivered in the receipts table if it arrived, or delete that pending receipt to authorize another attempt after checking the chat. Then retry the recording on the phone. [SDK service contract](https://github.com/facebookincubator/muse-gadget-sdk/blob/14aa2e13e94944892bc989ac9f9499643220455a/linux/src/musegadget/service.py)

## Pair directly from Open Pocket (development build)

Open **Settings → Agent → Muse**, enter your personal Gadget SDK token, and choose **Continue**. Open Pocket shows the gadget name, an action to open Muse, and a link to the desktop helper. Approve the matching device in Muse. Open Pocket then creates a dedicated Muse side chat by sending its setup message. Look for **Open Pocket recording notes** in the first message. The instructions ask Muse to use your usual note-taking workflow, treat transcripts as quoted speech, keep their original language, and capture decisions and next steps. Use **Agent instructions** to customize how future recordings are handled.

Return to **Agent** to see the connection status. If you paired on an earlier version, choose **Set up Open Pocket chat**. Sending your next recording also completes this step automatically. **Check connection** posts a short check in the same chat. Delivery is confirmed when Muse acknowledges the message with an ID. **Disconnect** forgets the credentials on this phone after confirmation. To revoke the gadget in Muse, remove it in Muse’s device settings. If you have never configured routing, verification selects Paired Muse for future transcripts. You can select Paired Muse explicitly in transcript destination settings. Existing jobs keep their original destination.

[Muse Pair desktop helper](https://github.com/OmiroAI/muse-pair)

### When Muse is temporarily unreachable

Open the Muse app, return to Open Pocket, and tap **Retry delivery** on the recording (or retry setup from **Settings → Agent → Muse**). The Muse gateway can return HTTP 502 while the device can still find the VM. Opening Muse has restored connectivity in testing. If delivery is marked uncertain, check the side chat for the recording before trying again. [Upstream Gadget SDK report #529](https://github.com/facebookincubator/muse-gadget-sdk/issues/529)
