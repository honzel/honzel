package com.honzel.core.util.web;

import com.honzel.core.constant.ArrayConstants;
import com.honzel.core.util.bean.BeanHelper;
import com.honzel.core.util.text.TextUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.PostConstruct;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.zip.GZIPInputStream;

/**
 * WEB Utils for request
 * @author honzel
 *
 */
public class WebUtils {
    private static final Logger LOG = LoggerFactory.getLogger(WebUtils.class);
    public static final Charset    DEFAULT_CHARSET = StandardCharsets.UTF_8;
    public static final String     METHOD_POST     = "POST";
    public static final String     METHOD_GET      = "GET";
    public static final String     CONTENT_TYPE_KEY = "Content-Type";

    private static final int DEFAULT_CONNECT_TIMEOUT = 2000;
    private static final int DEFAULT_READ_TIMEOUT = 10000;
    private static final int DEFAULT_UPLOAD_TIMEOUT = 100000;


    protected HostnameVerifier verifier;
    protected SSLSocketFactory socketFactory;
    protected TrustManager trustManager;
    protected CookieHandler cookieHandler;
    private static class DefaultTrustManager implements X509TrustManager {
        private static final X509Certificate[] EMPTY_CERTIFICATES = {};
        public X509Certificate[] getAcceptedIssuers() {
            return EMPTY_CERTIFICATES;
        }
        public void checkClientTrusted(X509Certificate[] chain, String authType) {
            if ((chain != null) && (chain.length > 0) && !"UNKNOWN".equals(authType)) {
                LOG.debug("不检验客户端证书: {}", authType);
            }
        }
        public void checkServerTrusted(X509Certificate[] chain, String authType) {
            if ((chain != null) && (chain.length > 0) && !"UNKNOWN".equals(authType)) {
                LOG.debug("不检验服务端证书: {}", authType);
            }
        }
    }

    private static volatile WebUtils utils;
    protected WebUtils() {}

    @PostConstruct
    protected void init() {
        initSSLContext();
        synchronized (WebUtils.class) {
            utils = this;
        }
    }


    private static WebUtils getInstance() {
        if (utils == null) {
            synchronized (WebUtils.class) {
                if (utils == null) {
                    new  WebUtils().init();
                }
            }
        }
        return utils;
    }

    private void initSSLContext() {
        try {
            socketFactory = initSSLSocketFactory();
            if (socketFactory == null) {
                SSLContext ctx = SSLContext.getInstance("TLS");
                KeyManager[] km = new KeyManager[0];
                TrustManager trust = initTrustManager();
                if (trust == null) {
                    trust = new DefaultTrustManager();
                }
                TrustManager[] tm = new TrustManager[]{trust};
                ctx.init(km, tm, new SecureRandom());
                // 初始化客户端
                SSLSessionContext context = ctx.getClientSessionContext();
                context.setSessionTimeout(15);
                context.setSessionCacheSize(1000);
                // 初始化参数
                socketFactory = ctx.getSocketFactory();
                trustManager = trust;
            }
            verifier = initHostnameVerifier();
        } catch (Exception e) {
            LOG.error("initialize SSL SSLContext fail: {}", e.getMessage(), e);
        }
        if (socketFactory != null && verifier == null) {
            verifier = (hostname, session) -> {
                return false;//默认认证不通过，进行证书校验。
            };
        }
    }


    protected HostnameVerifier initHostnameVerifier() {
        return null;
    }
    protected SSLSocketFactory initSSLSocketFactory() {
        return null;
    }
    protected TrustManager initTrustManager() {
        return null;
    }
    protected CookieHandler initDefaultCookieHandler() {
        return null;
    }

    /**
     * 获取默认的连接超时时间(ms)
     * @return 连接超时时间(ms)
     */
    protected int getDefaultConnectTimeout() {
        return DEFAULT_CONNECT_TIMEOUT;
    }

    /**
     * 获取默认的读取超时(ms)
     * @return 读取超时(ms)
     */
    protected int getDefaultReadTimeout() {
        return DEFAULT_READ_TIMEOUT;
    }

    /**
     * 获取上传超时(ms)
     * @return 上传超时(ms)
     */
    protected int getDefaultUploadReadTimeout() {
        return DEFAULT_UPLOAD_TIMEOUT;
    }

    /**
     * 获取默认的字符集
     * @return 默认字符集
     */
    protected Charset getDefaultCharset() {
        return DEFAULT_CHARSET;
    }

    /**
     * 准备请求参数
     *
     * @param conn    连接
     * @param content 参数
     * @param data    参数内容
     * @param charset 字符集
     * @return 处理后的参数
     */
    protected byte[] prepareRequestBody(URLConnection conn, String content, byte[] data, Charset charset) {
        if (content == null) {
            URL url = conn.getURL();
            if (url != null) {
                content = url.getQuery();
            }
        }
        LOG.debug("content: {}", content);
        return data;
    }
    /**
     * 是否启用Cookie管理
     * @param enabled 是否启用cookie
     */
    public static void setCookieEnabled(boolean enabled) {
        if (enabled) {
            WebUtils instance = getInstance();
            CookieHandler cookieHandler = instance.cookieHandler;
            if (cookieHandler == null) {
                if ((cookieHandler = instance.initDefaultCookieHandler()) == null) {
                    cookieHandler = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
                }
                instance.cookieHandler = cookieHandler;
            }
            CookieManager.setDefault(cookieHandler);
        } else {
            CookieManager.setDefault(null);
        }
    }

    /**
     * 获取Cookie管理器
     * @return
     */
    public static CookieHandler getCookieHandler() {
        return CookieManager.getDefault();
    }



    /**
     * 执行HTTP POST请求。
     *
     * @param url 请求地址
     * @param textParams 请求参数
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, Map<String, ?> textParams) throws IOException {
        return doPost(url, textParams, (Charset) null, null);
    }
    /**
     * 执行HTTP POST请求。
     *
     * @param url 请求地址
     * @param textParams 请求参数
     * @param charset 字符集，如UTF-8, GBK, GB2312
     * @param headerMap 请求头属性设置
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, Map<String, ?> textParams, Charset charset, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        if (charset == null) {
            charset = instance.getDefaultCharset();
        }
        return doPost(url, textParams, charset, instance.getDefaultConnectTimeout(), instance.getDefaultReadTimeout(), headerMap);
    }


    /**
     * 执行HTTP POST请求。
     *
     * @param url 请求地址
     * @param textParams 请求参数对
     * @param charset 字符集，如UTF-8, GBK, GB2312
     * @param connectTimeout 连接超时时间
     * @param readTimeout 读取超时时间
     * @param headerMap 请求头属性设置
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, Map<String, ?> textParams, Charset charset, int connectTimeout, int readTimeout, Map<String, ?> headerMap) throws IOException {
        return doPost(url, buildQuery(textParams, charset), charset, connectTimeout, readTimeout, headerMap);
    }

    /**
     * 执行HTTP POST请求。
     *
     * @param url 请求地址
     * @param content 请求内容
     * @param charset 字符集，如UTF-8, GBK, GB2312
     * @param connectTimeout 连接超时时间
     * @param readTimeout 读取超时时间
     * @param headerMap 请求头属性设置
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, String content, Charset charset, int connectTimeout, int readTimeout, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        if (charset == null) {
            charset = instance.getDefaultCharset();
        }
        String contentType = instance.defaultContentType(headerMap, charset);
        return instance.doRequest0(instance.buildConnection(url, METHOD_POST, contentType, connectTimeout, readTimeout, headerMap), content, charset, true);
    }

    /**
     * 默认的Content-Type
     * @param headerMap 请求头属性设置
     * @param charset 字符集
     * @return Content-Type
     */
    protected String defaultContentType(Map<String, ?> headerMap, Charset charset) {
        if (headerMap != null && Objects.nonNull(headerMap.get(CONTENT_TYPE_KEY))) {
            // header已存在Content-Type
            return null;
        }
        return "application/x-www-form-urlencoded;charset=" + charset;
    }

    /**
     * 执行HTTP POST请求。
     *
     * @param url 请求地址
     * @param content 请求内容
     * @param headerMap 请求头属性设置
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, String content, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        return doPost(url, content, instance.getDefaultCharset(), instance.getDefaultConnectTimeout(), instance.getDefaultReadTimeout(), headerMap);
    }
    /**
     * 执行HTTP POST请求。
     *
     * @param url 请求地址
     * @param content 请求内容
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, String content) throws IOException {
        return doPost(url, content, null);
    }

    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @param charset 请求字符集
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doRequest(URLConnection conn, String content, Charset charset) throws IOException {
        return getInstance().doRequest0(conn, content, charset, true);
    }

    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @param charset 请求字符集
     * @param disconnect 是否断开连接
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doRequest(URLConnection conn, String content, Charset charset, boolean disconnect) throws IOException {
        return getInstance().doRequest0(conn, content, charset, disconnect);
    }
    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @param charset 请求字符集
     * @param disconnect 是否断开连接
     * @return 响应字符串
     * @throws IOException 异常
     */
    private String doRequest0(URLConnection conn, String content, Charset charset, boolean disconnect) throws IOException {
        if (conn == null) {
            throw new IOException("connection is null");
        }
        try {
            byte[] data = parseRequestData(conn, content, charset);
            return readAsString(getConnectionInputStream(conn, data, charset), getResponseCharset0(conn.getContentType(), charset));
        } finally {
            if (disconnect && conn instanceof HttpURLConnection) {
                ((HttpURLConnection)conn).disconnect();
            }
        }
    }


    private byte[] parseRequestData(URLConnection conn, String content, Charset charset) {
        if (charset == null) {
            charset = getDefaultCharset();
        }
        byte[] oriData = content != null && !content.isEmpty() ? content.getBytes(charset) : ArrayConstants.EMPTY_BYTE_ARRAY;
        return prepareRequestBody(conn, content, oriData, charset);
    }

    /**
     * 执行HTTP请求并获取输入流。
     * @param conn 请求连接
     * @param content 请求内容
     * @param charset 请求字符集
     * @return 响应输入流
     * @throws IOException 异常
     */
    private InputStream getConnectionInputStream(URLConnection conn, byte[] content, Charset charset) throws IOException {
        boolean isHttpConnected = conn instanceof HttpURLConnection;
        if (content != null && content.length > 0) {
            if (isHttpConnected && TextUtils.isEmpty(((HttpURLConnection)conn).getRequestMethod())) {
                ((HttpURLConnection)conn).setRequestMethod(METHOD_POST);
            }
            try (OutputStream out = conn.getOutputStream()) {
                out.write(content);
            } catch (Exception e) {
                LOG.warn("关闭输出流失败");
            }
        } else {
            if (isHttpConnected && TextUtils.isEmpty(((HttpURLConnection)conn).getRequestMethod())) {
                ((HttpURLConnection)conn).setRequestMethod(METHOD_GET);
            }
        }
        if (!isHttpConnected || isResponseSuccess((HttpURLConnection)conn)) {
            // 正常返回数据
            return applyResponseInputStream(conn.getInputStream(), conn.getContentEncoding());
        } else {
            // 异常返回数据
            int responseCode = ((HttpURLConnection) conn).getResponseCode();
            InputStream originInput = responseCode < 400 ? conn.getInputStream() : ((HttpURLConnection)conn).getErrorStream();
            InputStream input = applyResponseInputStream(originInput, conn.getContentEncoding());
            String msg = readAsString(input, getResponseCharset0(conn.getContentType(), charset));
            if (TextUtils.isEmpty(msg)) {
                throw new HttpResponseMessageException(responseCode, ((HttpURLConnection)conn).getResponseMessage());
            } else {
                throw new HttpResponseMessageException(responseCode , msg);
            }
        }
    }

    /**
     * 判断HTTP响应是否成功。
     * @param conn 请求连接
     * @return 布尔值
     * @throws IOException 异常
     */
    protected boolean isResponseSuccess(HttpURLConnection conn) throws IOException {
        return conn.getResponseCode() < 300;
    }


    private InputStream applyResponseInputStream(InputStream input, String contentEncoding) {
        if (input != null) {
            try {
                return convertResponseInputStream(input, contentEncoding);
            } catch (Throwable t) {
                LOG.warn("返回指定内容编码指定为[{}], 但进行编码转换时发生异常: {}", contentEncoding, t.getMessage(), t);
            }
        }
        return input;
    }
    
    protected InputStream convertResponseInputStream(InputStream input, String contentEncoding) throws Exception {
        if (TextUtils.isNotEmpty(contentEncoding) && contentEncoding.toLowerCase().contains("gzip")) {
            input = new GZIPInputStream(input);
        }
        return input;
    }


    public static void closeQuietly(Closeable closeable) {
        try {
            if (closeable != null) {
                closeable.close();
            }
        } catch (Exception e) {
            LOG.warn("{}流关闭失败", closeable.getClass().getName());
        }
    }
    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @param charset 请求字符集
     * @return 响应字节数组流
     * @throws IOException 异常
     */
    public static ByteArrayOutputStream doRequestAsStream(URLConnection conn, String content, Charset charset) throws IOException {
        return doRequestAsStream(conn, content, charset, true);
    }
    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @param charset 请求字符集
     * @param disconnect 是否断开连接
     * @return 响应字节数组流
     * @throws IOException 异常
     */
    public static ByteArrayOutputStream doRequestAsStream(URLConnection conn, String content, Charset charset, boolean disconnect) throws IOException {
        if (conn == null) {
            throw new IOException("connection is null");
        }
        WebUtils instance = getInstance();
        try {
            byte[] data = instance.parseRequestData(conn, content, charset);
            return readAsOutputStream(instance.getConnectionInputStream(conn, data, charset));
        } finally {
            if (disconnect && conn instanceof HttpURLConnection) {
                ((HttpURLConnection)conn).disconnect();
            }
        }
    }
    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @return 响应字节数组流
     * @throws IOException 异常
     */
    public static ByteArrayOutputStream doRequestAsStream(URLConnection conn, String content) throws IOException {
        return doRequestAsStream(conn, content, null);
    }
    /**
     * 执行HTTP请求。
     * @param conn 请求连接
     * @param content 请求内容
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doRequest(URLConnection conn, String content) throws IOException {
        return doRequest(conn, content, null);
    }

    /**
     * 执行带文件上传的HTTP POST请求。
     *
     * @param url 请求地址
     * @param textParams 文本请求参数
     * @param fileParams 文件请求参数
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, Map<String, ?> textParams,  Map<String, ? extends FileItem> fileParams) throws IOException {
        return doPost(url, textParams, fileParams, null);
    }
    /**
     * 执行带文件上传的HTTP POST请求。
     *
     * @param url 请求地址
     * @param textParams 文本请求参数
     * @param fileParams 文件请求参数
     * @param headerMap
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, Map<String, ?> textParams, Map<String, ? extends FileItem> fileParams, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        if (fileParams == null || fileParams.isEmpty()) {
            return doPost(url, textParams, instance.getDefaultCharset(), instance.getDefaultConnectTimeout(), instance.getDefaultReadTimeout(), headerMap);
        } else {
            return doPost(url, textParams, fileParams, instance.getDefaultCharset(), instance.getDefaultConnectTimeout(), instance.getDefaultUploadReadTimeout(), headerMap);
        }
    }

    /**
     * 执行带文件上传的HTTP POST请求。
     *
     * @param url 请求地址
     * @param textParams 文本请求参数
     * @param fileParams 文件请求参数
     * @param charset 字符集，如UTF-8, GBK, GB2312
     * @param connectTimeout 连接超时时间
     * @param readTimeout 读取超时时间
     * @param headerMap 请求头
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doPost(String url, Map<String, ?> textParams, Map<String, ? extends FileItem> fileParams, Charset charset, int connectTimeout, int readTimeout, Map<String, ?> headerMap)
            throws IOException {
        if (fileParams == null || fileParams.isEmpty()) {
            return doPost(url, textParams, charset, connectTimeout, readTimeout, headerMap);
        }
        WebUtils instance = getInstance();
        if (charset == null) {
            charset = instance.getDefaultCharset();
        }
        String boundary = String.valueOf(System.currentTimeMillis()); // 随机分隔线
        URLConnection conn = null;
        OutputStream out = null;
        try {
            conn = instance.buildConnection(url, METHOD_POST, null, connectTimeout, readTimeout, headerMap);
            String contentType;
            if (headerMap != null && TextUtils.isNotEmpty(contentType = TextUtils.toString(headerMap.get(CONTENT_TYPE_KEY)))) {
                contentType = TextUtils.putMapValue(contentType, "boundary", boundary);
            } else {
                contentType = "multipart/form-data;boundary=" + boundary + ";charset=" + charset;
            }
            conn.setRequestProperty(CONTENT_TYPE_KEY, contentType);
            out = conn.getOutputStream();
            byte[] entryBoundaryBytes = ("\r\n--" + boundary + "\r\n").getBytes(charset);
            if (textParams != null) { // 组装文本请求参数
                for (Entry<String, ?> textEntry : textParams.entrySet()) {
                    byte[] textBytes = getTextEntry(textEntry.getKey(), TextUtils.toString(textEntry.getValue()), charset);
                    out.write(entryBoundaryBytes);
                    out.write(textBytes);
                }
            }
            // 组装文件请求参数
            for (Entry<String, ? extends FileItem> fileEntry : fileParams.entrySet()) {
                FileItem fileItem = fileEntry.getValue();
                byte[] fileBytes = getFileEntry(fileEntry.getKey(), fileItem.getFileName(), fileItem.getMimeType(), charset);
                out.write(entryBoundaryBytes);
                out.write(fileBytes);
                out.write(fileItem.getContent());
            }
            // 添加额外的请求数据
            byte[] extraData = instance.prepareRequestBody(conn, contentType, null, charset);
            if (extraData != null && extraData.length > 0) {
                out.write(entryBoundaryBytes);
                out.write(extraData);
            }
            // 添加请求结束标志
            byte[] endBoundaryBytes = ("\r\n--" + boundary + "--\r\n").getBytes(charset);
            out.write(endBoundaryBytes);
            return readAsString(instance.getConnectionInputStream(conn, null, charset), instance.getResponseCharset0(conn.getContentType(), charset));
        } finally {
            closeQuietly(out);
            if (conn instanceof HttpURLConnection) {
                ((HttpURLConnection)conn).disconnect();
            }
        }
    }

    private static byte[] getTextEntry(String fieldName, String fieldValue, Charset charset) {
        String entry = "Content-Disposition:form-data;name=\"" +
                fieldName +
                "\"\r\nContent-Type:text/plain\r\n\r\n" +
                fieldValue;
        return entry.getBytes(charset);
    }

    private static byte[] getFileEntry(String fieldName, String fileName, String mimeType, Charset charset) {
        String entry = "Content-Disposition:form-data;name=\"" +
                fieldName +
                "\";filename=\"" +
                fileName +
                "\"\r\nContent-Type:" +
                mimeType +
                "\r\n\r\n";
        return entry.getBytes(charset);
    }

    /**
     * 执行HTTP GET请求。
     *
     * @param url 请求地址
     * @param textParams 请求参数
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doGet(String url, Map<String, ?> textParams) throws IOException {
        return doGet(url, textParams, null);
    }
    /**
     * 执行HTTP GET请求。
     *
     * @param url 请求地址
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doGet(String url) throws IOException {
        return doGet(url, (String) null);
    }

    /**
     * 执行HTTP GET请求。
     *
     * @param url 请求地址
     * @param textParams 请求参数
     * @param charset 字符集，如UTF-8, GBK, GB2312
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doGet(String url, Map<String, ?> textParams, Charset charset) throws IOException {
        WebUtils instance = getInstance();
        if (charset == null) {
            charset = instance.getDefaultCharset();
        }
        return doGet(url, buildQuery(textParams, charset), charset, instance.getDefaultConnectTimeout(), instance.getDefaultReadTimeout(), null);
    }

    /**
     * 执行HTTP GET请求。
     *
     * @param url 请求地址
     * @param params 请求参数
     * @param headerMap 请求头
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doGet(String url, String params, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        Charset defaultCharset = instance.getDefaultCharset();
        String contentType = instance.defaultContentType(headerMap, defaultCharset);
        return instance.doRequest0(instance.buildConnection(buildGetUrl(url, params), METHOD_GET, contentType, instance.getDefaultConnectTimeout(), instance.getDefaultReadTimeout(), headerMap), null, defaultCharset, true);
    }

    /**
     * 执行HTTP GET请求。
     *
     * @param url 请求地址
     * @param queryString 请求参数
     * @param charset 字符集，如UTF-8, GBK, GB2312
     * @param connectTimeout 连接超时时间
     * @param readTimeout 读取超时时间
     * @param headerMap 请求头
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doGet(String url, String queryString, Charset charset, int connectTimeout, int readTimeout, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        if (charset == null) {
            charset = instance.getDefaultCharset();
        }
        String contentType = instance.defaultContentType(headerMap, charset);
        return instance.doRequest0(instance.buildConnection(buildGetUrl(url, queryString), METHOD_GET, contentType, connectTimeout, readTimeout, headerMap), null, charset, true);
    }

    /**
     * 执行HTTP GET请求。
     *
     * @param url 请求地址
     * @param queryString 请求参数
     * @return 响应字符串
     * @throws IOException 异常
     */
    public static String doGet(String url, String queryString) throws IOException {
        return doGet(url, queryString, null);
    }

    /**
     * 获取连接
     * @param url 请求url
     * @param method 请求方法
     * @param contentType Content Type
     * @param connectTimeout 链接超时时间
     * @param readTimeout 读取超时时间
     * @param headerMap 请求头
     * @return 返回连接
     */
    public static URLConnection getConnection(String url, String method, String contentType, int connectTimeout, int readTimeout, Map<String, ?> headerMap) throws IOException {
        // 获取连接
        return getInstance().buildConnection(url, method, contentType, connectTimeout, readTimeout, headerMap);
    }


    /**
     * 获取连接
     * @param url 请求url
     * @param method 请求方法
     * @param contentType Content Type
     * @param connectTimeout 链接超时时间
     * @param readTimeout 读取超时时间
     * @param headerMap 请求头
     * @return 返回连接
     */
    protected URLConnection buildConnection(String url, String method, String contentType, int connectTimeout, int readTimeout, Map<String, ?> headerMap) throws IOException {
        try {
            URL endPoint = new URL(url);
            URLConnection conn;
            if ("https".equals(endPoint.getProtocol())) {
                HttpsURLConnection connHttps = (HttpsURLConnection) endPoint.openConnection();
                conn = connHttps;
                connHttps.setSSLSocketFactory(socketFactory);
                connHttps.setHostnameVerifier(verifier);
            } else {
                conn = endPoint.openConnection();
            }
            if (method != null && conn instanceof HttpURLConnection) {
                ((HttpURLConnection) conn).setRequestMethod(method);
            }
            conn.setDoInput(true);
            conn.setDoOutput(true);
            if (connectTimeout >= 0) {
                conn.setConnectTimeout(connectTimeout);
            }
            if (readTimeout >= 0) {
                conn.setReadTimeout(readTimeout);
            }
            if (contentType != null) {
                conn.setRequestProperty(CONTENT_TYPE_KEY, contentType);
            }
            if (headerMap != null && !headerMap.isEmpty()) {
                for (Entry<String, ?> entry : headerMap.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null) {
                        conn.setRequestProperty(entry.getKey(), entry.getValue().toString());
                    }
                }
            }
            return conn;
        } catch (IOException e) {
            LOG.warn("打开http连接时发生错误: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * 获取连接
     * @param url 请求url
     * @param method 请求方法
     * @param contentType Content Type
     * @return 返回连接
     */
    public static URLConnection getConnection(String url, String method, String contentType) throws IOException {
        return getConnection(url, method, contentType, null);
    }

    /**
     * 获取连接
     * @param url 请求url
     * @return 返回连接
     */
    public static URLConnection getConnection(String url) throws IOException {
        return getConnection(url, null, null, null);
    }

    /**
     * 获取连接
     * @param url 请求url
     * @param method 请求方法
     * @param contentType Content Type
     * @param headerMap 请求头
     * @return 返回连接
     */
    public static URLConnection getConnection(String url, String method, String contentType, Map<String, ?> headerMap) throws IOException {
        WebUtils instance = getInstance();
        return instance.buildConnection(url, method, contentType, instance.getDefaultConnectTimeout(), instance.getDefaultReadTimeout(), headerMap);
    }

    public static String buildGetUrl(String strUrl, String query) {
        if (TextUtils.isEmpty(query)) {
            return strUrl;
        }
        int index = strUrl.indexOf('?');
        if (index > 0 && index < strUrl.length() - 1) {
            if (strUrl.endsWith("&")) {
                strUrl = strUrl + query;
            } else {
                strUrl = strUrl + "&" + query;
            }
        } else {
            if (strUrl.endsWith("?")) {
                strUrl = strUrl + query;
            } else {
                strUrl = strUrl + "?" + query;
            }
        }
        return strUrl;
    }

    /**
     * 组装get参数
     * @param textParams 参数
     * @param charset 字符串集
     * @return 返回组装后字符串
     */
    public static String buildQuery(Map<String, ?> textParams, Charset charset) {
        return buildQuery(textParams, charset, null);
    }

    /**
     * 组装get参数
     * @param textParams 参数
     * @param charset 字符串集
     * @param ignoreKeys 忽略拼入的keys
     * @return 返回组装后字符串
     */
    public static String buildQuery(Map<String, ?> textParams, Charset charset, String ignoreKeys) {
        if (textParams == null || textParams.isEmpty()) {
            return null;
        }
        StringBuilder query = new StringBuilder();
        boolean hasParam = false;
        for (Entry<String, ?> entry : textParams.entrySet()) {
            String key = entry.getKey();
            if (ignoreKeys != null && TextUtils.containsValue(ignoreKeys, key)) {
                // 忽略的key
                continue;
            }
            String value = BeanHelper.convert(entry.getValue(), String.class);
            // 忽略参数名或参数值为空的参数
            if (value != null) {
                if (hasParam) {
                    query.append("&");
                } else {
                    hasParam = true;
                }
                query.append(key).append("=").append(encode(value, charset));
            }
        }
        return query.toString();
    }
    /**
     * 组装get参数
     * @param textParams 参数
     * @return 返回组装后字符串
     */
    public static String buildQuery(Map<String, ?> textParams) {
        return buildQuery(textParams, getInstance().getDefaultCharset());
    }


    /**
     * 读取成流
     * @param input 输入流，读取后会关闭流
     * @return 字节数组流
     * @throws IOException 异常
     */
    public static ByteArrayOutputStream readAsOutputStream(InputStream input) throws IOException {
        if (input == null) {
            return null;
        }
        try {
            int available = input.available();
            //
            ByteArrayOutputStream output = available > 0 ? new ByteArrayOutputStream(available) : new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int count;
            while ((count = input.read(buf)) != -1) {
                output.write(buf, 0, count);
            }
            return output;
        } finally {
            closeQuietly(input);
        }
    }
    /**
     * 读取成流
     * @param input 输入流，读取后会关闭流
     * @return 字符串内容
     * @throws IOException 异常
     */
    public static String readAsString(InputStream input, Charset charset) throws IOException {
        if (input == null) {
            return null;
        }
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(input, charset));
            StringWriter writer = new StringWriter();
            char[] chars = new char[256];
            int count;
            while ((count = reader.read(chars)) != -1) {
                writer.write(chars, 0, count);
            }
            return writer.toString();
        } finally {
            closeQuietly(input);
        }
    }

    /**
     * 获取内容类型中指定的字符集
     * @param contentType 内容类型
     * @param defaultCharset 默认字符集
     * @return
     */
    public static Charset getResponseCharset(String contentType, Charset defaultCharset) {
        return getInstance().getResponseCharset0(contentType, defaultCharset);
    }

    /**
     * 获取内容类型中指定的字符集
     * @param contentType 内容类型
     * @param defaultCharset 默认字符集
     * @return
     */
    private Charset getResponseCharset0(String contentType, Charset defaultCharset) {
        String charsetName = TextUtils.getMapValue(contentType, "charset", " ");
        if (Objects.nonNull(charsetName) && !(charsetName = charsetName.trim()).isEmpty()) {
            try {
                return Charset.forName(charsetName);
            } catch (Exception e) {
                LOG.warn("字符编码[{}]不支持", charsetName);
            }
        }
        return defaultCharset != null ? defaultCharset : getDefaultCharset();
    }

    /**
     * 使用默认的UTF-8字符集反编码请求参数值。
     *
     * @param value 参数值
     * @return 反编码后的参数值
     */
    public static String decode(String value) {
        return decode(value, getInstance().getDefaultCharset());
    }

    /**
     * 使用默认的UTF-8字符集编码请求参数值。
     *
     * @param value 参数值
     * @return 编码后的参数值
     */
    public static String encode(String value) {
        return encode(value, getInstance().getDefaultCharset());
    }

    /**
     * 使用指定的字符集反编码请求参数值。
     *
     * @param value 参数值
     * @param charset 字符集
     * @return 反编码后的参数值
     */
    public static String decode(String value, Charset charset) {
        if (charset != null && !TextUtils.isEmpty(value)) {
            try {
                value = URLDecoder.decode(value, charset.name());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return value;
    }

    /**
     * 使用指定的字符集编码请求参数值。
     *
     * @param value 参数值
     * @param charset 字符集
     * @return 编码后的参数值
     */
    public static String encode(String value, Charset charset) {
        if (charset != null && !TextUtils.isEmpty(value)) {
            try {
                value = URLEncoder.encode(value, charset.name());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return value;
    }

    public static String buildForm(String baseUrl, Map<String, ?> parameters) {
        StringBuilder sb = new StringBuilder();
        sb.append("<form name=\"submit_form\" method=\"post\" action=\"");
        sb.append(baseUrl);
        sb.append("\">\n");
        buildHiddenFields(sb, parameters);
        sb.append("<input type=\"submit\" value=\"submit\" style=\"display:none\" >\n");
        sb.append("</form>\n");
        sb.append("<script>document.forms[0].submit();</script>");
        return sb.toString();
    }

    private static void buildHiddenFields(StringBuilder sb, Map<String, ?> parameters) {
        if (parameters == null || parameters.isEmpty()) {
            return;
        }
        for (Entry<String, ?> entry : parameters.entrySet()) {
            String value = BeanHelper.convert(entry.getValue(), String.class);
            // 除去参数中的空值
            if (entry.getKey() == null || value == null)
                continue;
            buildHiddenField(sb, entry.getKey(), value);
        }
    }

    private static void buildHiddenField(StringBuilder sb, String key, String value) {
        sb.append("<input type=\"hidden\" name=\"");
        sb.append(key);
        sb.append("\" value=\"");
        //转义特殊字符
        if (value.indexOf('&') >= 0) {
            value = value.replace("&", "&amp;");
        }
        if (value.indexOf('<') >= 0) {
            value = value.replace("<", "&lt;");
        }
        if (value.indexOf('\"') >= 0) {
            value = value.replace("\"", "&quot;");
        }
        sb.append(value).append("\">");
    }

    /**
     * 获取文件的真实后缀名。目前只支持JPG, GIF, PNG, BMP四种图片文件。
     *
     * @param fileBytes 文件字节流
     * @return JPG, GIF, PNG or null
     */
    public static String getFileSuffix(byte[] fileBytes) {
        return FileTypeEnum.getFileType(fileBytes).getSuffix();
    }

    /**
     * 获取文件的真实媒体类型。目前只支持JPG, GIF, PNG, BMP四种图片文件。
     *
     * @param fileBytes 文件字节流
     * @return 媒体类型(MEME-TYPE)
     */
    public static String getMimeType(byte[] fileBytes) {
        return FileTypeEnum.getFileType(fileBytes).getMineType();
    }

}
