# Dearly mobile review

The elder and caregiver views share one daily schedule. It converts API instants to Vietnam time, matching the default backend APP_TIMEZONE. A deployment using a different schedule zone needs to supply that zone to the Android client. An unconfirmed dose does not establish whether someone actually took medication.

## Checks on a test device

Use a fictional account and a test server. Repeat with TalkBack on, a narrow display and enlarged text.

1. Open Trợ lý. Verify the selected tab is announced once. Start recording, then choose Hủy bản ghi before the silence timeout. Verify no audio is submitted. Deny microphone permission and confirm the error is announced.
2. Ask “Hôm nay uống thuốc gì?” and scroll through a long response. Check the transcript separately from the answer.
3. Give two outstanding doses the same name. The assistant should direct the user to Lịch thuốc. Check that the correct dose name and local time appear before recording.
4. Try “không đồng ý”, a different speaker, and a canceled confirmation. None should update the record. A complete affirmation still requires speaker verification and a grant.
5. Check an API time of 00:15 UTC. Both schedules and the voice prompt should show 07:15. Compare pending, snoozed, missed and taken entries. Only the elder may initiate a confirmation here.
6. In the caregiver view, check the unlinked state, then link a test relative. Edit a schedule. Check the keyboard leaves all times reachable, including the last of twelve. Duplicate times and 24:00 must prevent saving.
