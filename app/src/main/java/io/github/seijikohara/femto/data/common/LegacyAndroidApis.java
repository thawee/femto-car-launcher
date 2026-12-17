package io.github.seijikohara.femto.data.common;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.location.Address;
import android.location.Geocoder;
import java.io.IOException;
import java.util.List;

/** API 29 overloads used only below their modern replacements' API levels. */
public final class LegacyAndroidApis {
    private LegacyAndroidApis() {}

    public static List<ResolveInfo> queryActivities(PackageManager manager, Intent intent, int flags) {
        return manager.queryIntentActivities(intent, flags);
    }

    public static List<ResolveInfo> queryServices(PackageManager manager, Intent intent, int flags) {
        return manager.queryIntentServices(intent, flags);
    }

    public static ResolveInfo resolveActivity(PackageManager manager, Intent intent, int flags) {
        return manager.resolveActivity(intent, flags);
    }

    public static ApplicationInfo applicationInfo(PackageManager manager, String packageName)
            throws PackageManager.NameNotFoundException {
        return manager.getApplicationInfo(packageName, 0);
    }

    public static String installerPackageName(PackageManager manager, String packageName) {
        return manager.getInstallerPackageName(packageName);
    }

    public static List<Address> reverse(Geocoder geocoder, double latitude, double longitude) throws IOException {
        return geocoder.getFromLocation(latitude, longitude, 1);
    }

    public static List<Address> locate(Geocoder geocoder, String text) throws IOException {
        return geocoder.getFromLocationName(text, 1);
    }
}
