# Connect your personal Muse

## Pair directly from Open Pocket (development build)

Open **Settings → Agent → Muse**, enter your personal Gadget SDK token, and choose **Continue**. To make Open Pocket discoverable using the Muse Pair helper, open the helper on a nearby Bluetooth computer and follow its USB connection instructions. To approve Open Pocket, use an existing Muse-enabled device. Choose **Settings → Devices → Add a device** and approve the name shown by Open Pocket. Open Pocket then creates a dedicated Muse side chat by sending its setup message. Look for **Open Pocket recording notes** in the first message. The instructions ask Muse to use your usual note-taking workflow, treat transcripts as quoted speech, keep their original language, and capture decisions and next steps. Use **Agent instructions** to customize how future recordings are handled.

Return to **Agent** to see the connection status. If you paired on an earlier version, choose **Set up Open Pocket chat**. Sending your next recording also completes this step automatically. **Check connection** posts a short check in the same chat. Delivery is confirmed when Muse acknowledges the message with an ID. **Disconnect** forgets the credentials on this phone after confirmation. To revoke the gadget in Muse, remove it in Muse’s device settings. If you have never configured routing, verification selects Paired Muse for future transcripts. You can select Paired Muse explicitly in transcript destination settings. Existing jobs keep their original destination.

[Muse Pair desktop helper](https://github.com/OmiroAI/muse-pair)

### When Muse is temporarily unreachable

Open the Muse app, return to Open Pocket, and tap **Retry delivery** on the recording (or retry setup from **Settings → Agent → Muse**). The Muse gateway can return HTTP 502 while the device can still find the VM. Opening Muse has restored connectivity in testing. If delivery is marked uncertain, check the side chat for the recording before trying again. [Upstream Gadget SDK report #529](https://github.com/facebookincubator/muse-gadget-sdk/issues/529)
