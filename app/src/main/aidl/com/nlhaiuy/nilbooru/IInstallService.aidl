package com.nlhaiuy.nilbooru;

import android.os.ParcelFileDescriptor;

interface IInstallService {
    String install(in ParcelFileDescriptor fd, long size) = 1;
    void destroy() = 16777114;
}
