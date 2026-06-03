package com.yujing.uvc;

import java.io.File;

/**
 * 录制保存目录选项
 */
public class RecordDirOption {
    public final String label;
    public final File directory;

    public RecordDirOption(String label, File directory) {
        this.label = label;
        this.directory = directory;
    }

    @Override
    public String toString() {
        return label;
    }
}
