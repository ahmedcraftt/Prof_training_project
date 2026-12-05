
package amm.cssurvival.desktopmodule;

import amm.cssurvival.game.Cssurvival;
import com.jme3.system.AppSettings;

public class DesktopLauncher {

    public static void main(String[] args) {
        Cssurvival game = new Cssurvival();

        AppSettings settings = new AppSettings(true);
        settings.setTitle(Cssurvival.GAME_TITLE);
        settings.setResolution(1280, 720);
        settings.setVSync(true);

        game.setSettings(settings);
        game.setShowSettings(false);
        game.start();
    }
}
