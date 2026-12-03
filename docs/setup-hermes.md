# Send transcripts to Hermes

In Settings, open **Agent → Hermes** and copy the setup request into your own Hermes conversation. Hermes needs the Open Pocket skill and a phone-reachable HTTPS webhook gateway. Paste the encrypted reply into the setup form, check the address, then use **Send test message**. Save to select Hermes for future recordings.

The phone sends the transcript, recording ID, capture time, duration, optional recording context and agent instructions. Hermes checks the signature and returns a receipt for that delivery ID. A matching duplicate receipt also confirms delivery after an interrupted request. New recordings keep the agent selected when they entered the queue.

To check the notes workflow, use a short synthetic recording with a recognizable action, owner and due date. Check delivery on the phone, then check the resulting note in the destination configured by your agent. **Delivered** on the phone means the gateway accepted the transcript. Writing notes, routing them and sending notifications run under the agent’s own configuration.
