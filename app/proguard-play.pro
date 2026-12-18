# SPDX-License-Identifier: GPL-3.0-or-later
# Play build only. review-ktx 2.0.2 refers to an annotation from play-services-basement, which it doesn't depend on.
# It's a compile-time marker with no runtime use, so it's safe to ignore.
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
