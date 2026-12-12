# Send recording notes to your Muse

Open Pocket can send the written text of a recording to a separate conversation in your personal Muse. You can record, transcribe and summarize without connecting Muse.

## Start in Open Pocket

1. **Set up transcription.** Choose **Use this phone** to turn speech into text locally, or **Use a Whisper API** if you already have a transcription server. **Keep audio only** skips transcription. You can turn it on later in Settings.
2. **Choose summaries.** Pick a summary option or choose **Off**. Muse can receive transcripts either way.
3. **Choose Set up Muse** when asked about sending finished transcripts. **Maybe later** finishes setup. To return, open **Settings → Agent → Muse**. If you chose audio only, use this settings path after enabling transcription.

## Why a computer is involved

Meta’s current Gadget SDK pairs through Bluetooth. Muse looks for a nearby gadget and asks you whether it may connect to your account. Muse Pair makes a computer appear as that gadget. You approve it once in the official Muse app on a device where you’re already signed in. After setup, Open Pocket reaches Muse over the internet. The helper can close and the computer can turn off. [Official Muse Gadget SDK pairing guide](https://github.com/facebookincubator/muse-gadget-sdk/blob/main/linux/README.md)

## Pair without a USB cable

1. **On the computer**, download the Muse Pair build for your operating system, extract it and open **MusePair**. Leave **Pair on this computer without USB** selected. The computer needs Bluetooth and internet access. On Linux, use an idle Bluetooth adapter. Freeing your usual adapter disconnects devices using it, including your mouse and keyboard. A spare adapter avoids that interruption. [Muse Pair desktop builds](https://github.com/OmiroAI/muse-pair/actions/workflows/build.yml)
2. **Still on the computer**, choose **Open Muse token portal**. Sign in to your Muse account, create a **personal Gadget SDK token**, copy it, and paste it into the helper. This first token lets the helper start setup. Choose **Start pairing** and leave the window open. It will show a gadget name. [Muse token portal](https://gadgets.muse.ai/settings/sdk-tokens)
3. **In the official Muse app**, use any device signed in to your Muse. Open **Settings → Devices → Add a device**. Allow nearby devices and community gadgets if prompted. Select the name shown on the computer, review the access prompt and approve. If asked about Wi-Fi, choose **Use current connection**.
4. **Back on the computer**, wait for **Approved**. Choose **Save to file** and transfer the file privately to your phone, or choose **Copy pairing token** and transfer the copied text. This second token contains the approved connection. Anyone who has it can connect to your Muse.
5. **In Open Pocket**, choose **Import pairing file** and select the transferred file. If you transferred text, choose **Paste pairing token**, then **Connect to Muse**. Wait for **Connected**. Open Muse and look for the conversation whose first setup message begins **Open Pocket recording notes**.
6. **Try a short recording.** Once it has a transcript, check the recording’s delivery status and look for Muse’s response in the recording chat. If another destination was already configured, choose **Settings → Agent → Transcript destination → Paired Muse** to send future transcripts there. **Check connection** sends a short check to the recording chat.

## How a transcript reaches Muse

For each recording, Open Pocket posts a short request in your recording chat. Muse reads the transcript, its context and your instructions directly from the phone as a temporary text file. Only that recording is available to the gadget command. Keep the phone online until delivery finishes. Open Pocket marks the recording delivered when Muse confirms it received the whole file. If the connection drops, check the chat before retrying because Muse may already have read some or all of the notes.

## If you already use the USB relay

In Open Pocket choose **Use USB relay instead**. Paste your personal Gadget SDK token there and tap **Start USB pairing**. On a trusted computer, install Android Platform Tools. Connect your phone with a USB data cable, enable USB debugging and approve the computer. In Muse Pair, clear **Pair on this computer without USB** and choose **Start pairing**. Approve the matching gadget in Muse and return to Open Pocket. After confirmation, unplug and turn USB debugging off. [USB relay troubleshooting](https://github.com/OmiroAI/muse-pair/blob/main/docs/setup.md)

## Manage the connection

**Recording chat ID** is optional. Pairing again with the same Muse username reuses its remembered recording chat on this installation. When there is no remembered chat, Open Pocket uses its default. Enter another side chat’s UUID and choose **Save** to route future notes there. **Use default → Save** restores the default.

**Disconnect** forgets the credentials on this phone. To revoke the gadget’s access, remove it in Muse’s device settings. **Agent instructions** changes how future notes are handled.

### When Muse is temporarily unreachable

Open the Muse app, return to Open Pocket, and tap **Retry delivery** on the recording (or retry setup from **Settings → Agent → Muse**). The Muse gateway can return HTTP 502 while the device can still find the VM. Opening Muse has restored connectivity in testing. If delivery is marked uncertain, check the side chat for the recording before trying again. [Upstream Gadget SDK report #529](https://github.com/facebookincubator/muse-gadget-sdk/issues/529)
