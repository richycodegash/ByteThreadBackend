package com.jamboSwift.ByteThread.Controllers;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AssetLinks {

    @GetMapping(value = "/.well-known/assetlinks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> getAssetLinks() {
        /*String json = "[{\n" +
                "  \"relation\": [\"delegate_permission/common.handle_all_urls\"],\n" +
                "  \"target\": {\n" +
                "    \"namespace\": \"android_app\",\n" +
                "    \"package_name\": \"com.example.bytethread\",\n" +
                "    \"sha256_cert_fingerprints\": [\n" +
                "      \"18:48:1A:19:DA:6B:39:50:71:19:3A:70:65:48:DD:99:32:0F:36:11:64:2D:EA:EA:6B:46:49:9D:B1:15:A3:D3\"\n" +
                "    ]\n" +
                "  }\n" +
                "}]";*/
        String json = """
        [{
          "relation": ["delegate_permission/common.handle_all_urls"],
          "target": {
            "namespace": "android_app",
            "package_name": "com.example.bytethread",
            "sha256_cert_fingerprints": [
              "18:48:1A:19:DA:6B:39:50:71:19:3A:70:65:48:DD:99:32:0F:36:11:64:2D:EA:EA:6B:46:49:9D:B1:15:A3:D3",
              "24:BD:4B:E3:91:0E:F9:FC:FD:8E:82:28:B3:05:D5:AC:65:66:98:A7:7E:70:76:0C:1F:C0:05:A1:88:F2:3E:60"
            ]
          }
        }]
        """;
        return ResponseEntity.ok(json);
    }
}
