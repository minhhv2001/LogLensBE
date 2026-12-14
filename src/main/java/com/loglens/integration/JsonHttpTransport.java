package com.loglens.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Bounded, non-redirecting HTTP. Error response content is never included in exceptions or logs. */
@Component
public class JsonHttpTransport {
    public static final class Response {
        public final int status,retryAfterSeconds;public final JsonNode json;
        public Response(int status,int retryAfterSeconds,JsonNode json){this.status=status;this.retryAfterSeconds=retryAfterSeconds;this.json=json;}
    }
    private final ObjectMapper mapper;
    public JsonHttpTransport(ObjectMapper mapper){this.mapper=mapper;}
    public Response post(URI uri,Map<String,String> headers,JsonNode body,int connectTimeoutMs,int readTimeoutMs){
        HttpURLConnection connection=null;
        try{
            connection=(HttpURLConnection)uri.toURL().openConnection();connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(connectTimeoutMs);connection.setReadTimeout(readTimeoutMs);connection.setRequestMethod("POST");
            connection.setDoOutput(true);connection.setRequestProperty("Content-Type","application/json; charset=UTF-8");connection.setRequestProperty("Accept","application/json");
            for(Map.Entry<String,String> header:headers.entrySet())connection.setRequestProperty(header.getKey(),header.getValue());
            byte[] payload=mapper.writeValueAsBytes(body);connection.setFixedLengthStreamingMode(payload.length);
            try(OutputStream out=connection.getOutputStream()){out.write(payload);}
            int status=connection.getResponseCode(),retry=0;
            try{retry=Math.min(3600,Math.max(0,Integer.parseInt(connection.getHeaderField("Retry-After"))));}catch(NumberFormatException ignored){}
            InputStream source=status>=400?connection.getErrorStream():connection.getInputStream();
            JsonNode json=NullNode.getInstance();
            if(source!=null)try(InputStream in=source;ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int read;
                while((read=in.read(buffer))!=-1){if(read>262144-bytes.size())throw new ProcessingFailure("PROVIDER_RESPONSE_TOO_LARGE");bytes.write(buffer,0,read);}
                try{JsonNode parsed=mapper.readTree(bytes.toByteArray());if(parsed!=null)json=parsed;}catch(IOException invalid){if(status>=200&&status<300)throw new ProcessingFailure("PROVIDER_INVALID_JSON");}
            }
            return new Response(status,retry,json);
        }catch(ProcessingFailure failure){throw failure;}
        catch(IOException failure){throw new ProcessingFailure("PROVIDER_NETWORK_ERROR");}
        finally{if(connection!=null)connection.disconnect();}
    }
}
