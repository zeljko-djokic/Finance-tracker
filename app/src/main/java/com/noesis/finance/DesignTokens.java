package com.noesis.finance;

import android.content.Context;
import android.content.res.Configuration;

/** Central product palette and density-independent spacing. */
public final class DesignTokens {
  public static final int SCREEN = 20, GAP = 16, CARD = 20, RADIUS = 20, TOUCH = 48;
  public final boolean dark;
  public final int background, surface, text, secondary, teal, blue, amber, red, border;

  public DesignTokens(Context context) {
    dark =
        (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    background = dark ? 0xff0c1421 : 0xfff3f6fa;
    surface = dark ? 0xff152334 : 0xffffffff;
    text = dark ? 0xffedf3fa : 0xff14263c;
    secondary = dark ? 0xffaabdd0 : 0xff51647b;
    teal = dark ? 0xff77ddc4 : 0xff006c58;
    blue = dark ? 0xffaac7ff : 0xff285aa7;
    amber = dark ? 0xffffcf91 : 0xff805200;
    red = dark ? 0xffffb4ab : 0xffa62929;
    border = dark ? 0xff2a3b50 : 0xffdde5ee;
  }
}
