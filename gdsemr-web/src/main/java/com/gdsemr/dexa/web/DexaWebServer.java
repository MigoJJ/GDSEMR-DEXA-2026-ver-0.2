package com.gdsemr.dexa.web;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gdsemr.dexa.core.model.DxaScanData;
import com.gdsemr.dexa.core.model.OverallDxaDiagnosis;
import com.gdsemr.dexa.web.dto.InterpretRequest;
import com.gdsemr.dexa.web.dto.SaveEmrRequest;
import com.gdsemr.dexa.web.dto.SaveEmrResponse;
import com.gdsemr.dexa.web.service.DexaWebService;
import io.javalin.Javalin;
import io.javalin.http.ContentType;
import io.javalin.http.HttpStatus;
import io.javalin.http.UploadedFile;
import io.javalin.http.staticfiles.Location;
import io.javalin.json.JavalinJackson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

public class DexaWebServer {

    private static final Logger logger = LoggerFactory.getLogger(DexaWebServer.class);
    private final DexaWebService webService;
    private final Javalin app;

    public DexaWebServer() {
        this(new DexaWebService());
    }

    public DexaWebServer(DexaWebService webService) {
        this.webService = webService;

        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        this.app = Javalin.create(config -> {
            config.jsonMapper(new JavalinJackson(objectMapper, false));
            config.staticFiles.add(staticFiles -> {
                staticFiles.hostedPath = "/";
                staticFiles.directory = "/public";
                staticFiles.location = Location.CLASSPATH;
            });
            config.http.defaultContentType = "application/json";
        });

        this.app.before(ctx -> {
            ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
            ctx.header("Pragma", "no-cache");
            ctx.header("Expires", "0");
        });

        setupRoutes();
    }

    public void start(int port) {
        try {
            webService.init();
        } catch (Exception e) {
            logger.error("Failed to initialize database schema", e);
        }
        app.start("0.0.0.0", port);
        printStartupBanner(port);
    }

    private void printStartupBanner(int port) {
        System.out.println("=====================================================================");
        System.out.println("  GDSEMR-DEXA-2026 : 웹 서버가 성공적으로 시작되었습니다!");
        System.out.println("---------------------------------------------------------------------");
        System.out.println("  [1] 현재 이 컴퓨터에서 접속:");
        System.out.println("      ▶ http://localhost:" + port);
        System.out.println("");
        System.out.println("  [2] 원내 다른 컴퓨터(진료실/판독실)에서 접속:");

        List<String> ips = getLocalIpAddresses();
        if (ips.isEmpty()) {
            System.out.println("      ▶ http://<이_컴퓨터_IP>:" + port);
        } else {
            for (String ip : ips) {
                System.out.println("      ▶ http://" + ip + ":" + port);
            }
        }
        System.out.println("---------------------------------------------------------------------");
        System.out.println("  ※ 다른 PC에서 접속이 안 될 때 (무한로딩/연결실패):");
        System.out.println("     1) 윈도우 방화벽에서 8080 포트 허용 (open-firewall.bat 실행)");
        System.out.println("     2) 두 컴퓨터가 동일한 원내 Wi-Fi / 공유기에 연결되었는지 확인");
        System.out.println("=====================================================================");
    }

    public static List<String> getLocalIpAddresses() {
        List<String> ips = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (iface.isLoopback() || !iface.isUp()) continue;
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        String host = addr.getHostAddress();
                        if (!host.startsWith("127.")) {
                            ips.add(host);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return ips;
    }

    public void stop() {
        app.stop();
    }

    public int port() {
        return app.port();
    }

    private void setupRoutes() {
        app.get("/api/dexa/health", ctx -> {
            ctx.json(Map.of(
                    "status", "UP",
                    "system", "GDSEMR-DEXA-2026",
                    "standard", "HIRA Notice 2025-132 / ISCD 2023"
            ));
        });

        app.post("/api/dexa/parse", ctx -> {
            UploadedFile uploadedFile = ctx.uploadedFile("file");
            if (uploadedFile == null) {
                ctx.status(HttpStatus.BAD_REQUEST).json(Map.of("error", "DICOM 파일이 첨부되지 않았습니다."));
                return;
            }
            try (InputStream in = uploadedFile.content()) {
                DxaScanData scanData = webService.parseDicom(in, uploadedFile.filename());
                OverallDxaDiagnosis diagnosis = webService.interpret(scanData, null, null, null, null);
                ctx.json(Map.of(
                        "scanData", scanData,
                        "initialDiagnosis", diagnosis
                ));
            } catch (Exception e) {
                logger.error("Error parsing DICOM: {}", e.getMessage(), e);
                ctx.status(HttpStatus.UNPROCESSABLE_CONTENT).json(Map.of(
                        "error", "DICOM 파싱 오류: " + e.getMessage()
                ));
            }
        });

        app.post("/api/dexa/interpret", ctx -> {
            InterpretRequest req = ctx.bodyAsClass(InterpretRequest.class);
            if (req.scanData() == null) {
                ctx.status(HttpStatus.BAD_REQUEST).json(Map.of("error", "scanData는 필수입니다."));
                return;
            }
            OverallDxaDiagnosis diag = webService.interpret(
                    req.scanData(),
                    req.clinicalFlags(),
                    req.lastDenosumabDate(),
                    req.priorDxaDate(),
                    req.evaluationDate()
            );
            ctx.json(diag);
        });

        app.post("/api/dexa/save", ctx -> {
            SaveEmrRequest req = ctx.bodyAsClass(SaveEmrRequest.class);
            if (req.scanData() == null || req.diagnosis() == null) {
                ctx.status(HttpStatus.BAD_REQUEST).json(new SaveEmrResponse(false, null, "scanData와 diagnosis가 모두 필요합니다."));
                return;
            }
            try {
                long examId = webService.saveToEmr(req.scanData(), req.diagnosis());
                ctx.json(new SaveEmrResponse(true, examId, "EMR 저장이 완료되었습니다. (검사 ID: " + examId + ")"));
            } catch (Exception e) {
                logger.error("Failed to save EMR: {}", e.getMessage(), e);
                ctx.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .json(new SaveEmrResponse(false, null, "저장 실패: " + e.getMessage()));
            }
        });

        app.get("/api/dexa/criteria", ctx -> {
            String lang = ctx.queryParam("lang") != null ? ctx.queryParam("lang") : "ko";
            try {
                String criteria = webService.loadCriteria(lang);
                ctx.contentType("text/plain; charset=utf-8").result(criteria);
            } catch (Exception e) {
                ctx.status(HttpStatus.NOT_FOUND).json(Map.of("error", e.getMessage()));
            }
        });
    }

    public static void main(String[] args) {
        int port = 8080;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            try {
                port = Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {}
        }
        DexaWebServer server = new DexaWebServer();
        server.start(port);
    }
}
