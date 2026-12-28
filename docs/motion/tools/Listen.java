package game.gui.sound;

import game.gui.Settings;
import java.io.*;
import javax.sound.sampled.*;

/** Offline audition of exactly the mixer used on the desktop. */
public final class Listen {
    // Without a chosen profile folder this check keeps its own, so it never touches the player's saves.
    static {
        if (System.getProperty("doorwayderby.home") == null)
            System.setProperty("doorwayderby.home", "target/check-profile");
    }

    public static void main(String[] args) throws Exception {
        var sound = new Sound(Settings.CURRENT);
        var data = new ByteArrayOutputStream();
        for (int block = 0; block < 170; block++) {
            if (block == 30) sound.match(true);
            if (block >= 50 && block % 6 == 2 && (block - 50) / 6 < Sound.Cue.values().length - 1)
                sound.cue(Sound.Cue.values()[(block - 50) / 6]);
            if (block == 148) sound.cue(Sound.Cue.DEFEAT);
            byte[] samples = new byte[4410];
            sound.mix(samples);
            data.write(samples);
        }
        AudioFormat format = new AudioFormat(Score.RATE, 16, 1, true, false);
        try (var stream = new AudioInputStream(new ByteArrayInputStream(data.toByteArray()), format, data.size()/2)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, new File(args[0]));
        }
    }
}
