package ai.omiro.openpocket;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class AgentApi {
    static final class Failure extends IOException { final String safe; Failure(String message){super(message);safe=message;} }
    static String validUrl(String value) throws Exception {
        URI uri=new URI(value.trim());String host=uri.getHost();
        boolean loopback=BuildConfig.DEBUG && "http".equals(uri.getScheme()) && ("127.0.0.1".equals(host)||"localhost".equals(host));
        if((!"https".equals(uri.getScheme())&&!loopback)||host==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)throw new Failure("Use a valid HTTPS service URL");
        return value.trim().replaceAll("/+$","");
    }
    static String digest(File file)throws Exception {
        MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}return hex(d.digest());
    }
    static String recordingId(Recording r)throws Exception{return hex(MessageDigest.getInstance("SHA-256").digest(r.id.getBytes(StandardCharsets.UTF_8)));}
    private static String hex(byte[] bytes){StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(java.util.Locale.US,"%02x",b&255));return out.toString();}
}
