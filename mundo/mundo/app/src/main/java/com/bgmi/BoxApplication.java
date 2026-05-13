package com.bgmi;

import android.app.Application;
import android.content.Context;
import top.niunaijun.blackbox.BlackBoxCore;
import java.io.File;
import net_62v.external.MetaActivationManager;
import org.lsposed.lsparanoid.Obfuscate;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;

@Obfuscate
public class BoxApplication extends Application {

    static {
        try {
            System.loadLibrary("akshit");
        } catch (UnsatisfiedLinkError ignored) {
        }
    }
    
    public static native String getSdkKey();

    private static String getActivationKey() {
        try {
            String sdkKey = getSdkKey();
            if (sdkKey != null && !sdkKey.trim().isEmpty()) {
                return sdkKey.trim();
            }
        } catch (UnsatisfiedLinkError ignored) {
        }
        return "0EGLY8S7";
    }
    
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            BlackBoxCore.get().doAttachBaseContext(base, new ClientConfiguration() {
                @Override
                public String getHostPackageName() {
                    return base.getPackageName();
                }

                @Override
                public boolean isEnableDaemonService() {
                    return false;
                }

                @Override
                public boolean requestInstallPackage(File file, int userId) {
                    return false;
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            BlackBoxCore.get().doCreate();
        } catch (Exception exception) {
            exception.printStackTrace();
        }
        try {
            MetaActivationManager.activateSdk(getActivationKey());
        } catch (Exception | UnsatisfiedLinkError exception) {
            exception.printStackTrace();
        }
    }
}
