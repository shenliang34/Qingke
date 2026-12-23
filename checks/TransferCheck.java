package cn.qingke.widget;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.Arrays;

/** JVM integration check. Arguments come from the release metadata, without GitHub credentials. */
public final class TransferCheck {
    public static void main(String[] args) throws Exception {
        URL url = new URL(args[0]);
        File old = new File(args[1]), result = new File(args[2]);
        long source = Long.parseLong(args[3]), size = Long.parseLong(args[4]);
        long start = Long.parseLong(args[6]), length = Long.parseLong(args[7]);
        String sha = args[5], art = args[8];
        if (old.getCanonicalFile().equals(result.getCanonicalFile())) throw new IllegalArgumentException();
        char[] invalid = new char[64];
        Arrays.fill(invalid,'0');
        try {
            ApkTransfer.rebuild(url,result,old,source,size,sha,start,length,new String(invalid));
            throw new AssertionError("Modified artwork was accepted");
        } catch (IOException expected) {
            if (!expected.getMessage().contains("Artwork")) throw expected;
        }
        ApkTransfer.rebuild(url,result,old,source,size,sha,start,length,art);
        if (result.length() != size || !sha.equals(ApkTransfer.sha256(result,0,size)))
            throw new AssertionError("APK mismatch");
        System.out.println("Verified " + size + " bytes with " + (size-length) + " downloaded");
    }
}
