# Android audio import smoke checks

1. Open a new multitrack project, tap **Import audio file** and choose a WAV file from Downloads. Repeat with MP3, AAC/M4A, FLAC and Ogg. For each file check that a new clip starts at 0:00, has roughly the expected duration, and plays at the intended speed.
2. Restart the app after importing. The clip should still play even if the original was moved. Confirm that importing did not modify the original.
3. On a project with an imported backing track, enable **Playback while recording**, use headphones and record a new microphone track. Listen to both tracks together and save the mix as WAV.
4. Cancel the picker and try an unsupported or damaged audio file. Neither should add an empty clip. Check that the import button is disabled during a microphone take and when there is no free track slot.
5. Rotate while the picker is open. The chosen track should go into the project from which the picker was launched.
