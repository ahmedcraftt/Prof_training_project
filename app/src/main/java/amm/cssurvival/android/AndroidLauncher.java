package amm.cssurvival.android;

import com.jme3.app.AndroidHarness;
import amm.cssurvival.game.Cssurvival;


public class AndroidLauncher extends AndroidHarness {

    public AndroidLauncher() {
        appClass = Cssurvival.class.getCanonicalName();
    }
}
