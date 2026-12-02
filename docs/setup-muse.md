# Connect your personal Muse

Open Pocket can send transcripts to the main conversation in your existing Muse. The optional bridge runs on a Linux device paired with your Muse using Meta’s Gadget SDK. Other Open Pocket destinations work independently of the bridge.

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

In **Settings → Connect Muse**, open the Muse Gadgets portal on the phone and copy your personal Gadget SDK token. Return to Open Pocket, select **Paste SDK token**, then **Start pairing**. On a trusted nearby computer, run Muse Pair and connect the phone. In the official Muse app approve the exact gadget shown by the helper and choose your current connection. After Open Pocket shows **Paired**, close the helper and tap **Send test message**. Open Pocket checks the reply for the code it generated for this send. The desktop CLI accepts `--cli --json` and reports whether the phone confirmed receipt of the grant. [Muse Pair](https://github.com/OmiroAI/muse-pair)

This flow was verified on a Pixel with a Linux helper. Direct pairing and test messaging leave your recording routes intact.
