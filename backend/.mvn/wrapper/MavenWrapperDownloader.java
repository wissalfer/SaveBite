/*
 * Copyright 2007-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0.
 */
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.util.Properties;

public class MavenWrapperDownloader {
    public static void main(String[] args) throws Exception {
        String base = new File(".").getCanonicalPath();
        File propertiesFile = new File(base, ".mvn/wrapper/maven-wrapper.properties");
        Properties properties = new Properties();
        try (var input = java.nio.file.Files.newInputStream(propertiesFile.toPath())) {
            properties.load(input);
        }
        String version = properties.getProperty("wrapperVersion", "3.3.2");
        String url = "https://repo.maven.apache.org/maven2/org/apache/maven/wrapper/maven-wrapper/"
                + version + "/maven-wrapper-" + version + ".jar";
        File jar = new File(base, ".mvn/wrapper/maven-wrapper.jar");
        try (ReadableByteChannel channel = Channels.newChannel(new URL(url).openStream());
             FileOutputStream output = new FileOutputStream(jar)) {
            output.getChannel().transferFrom(channel, 0, Long.MAX_VALUE);
        } catch (IOException exception) {
            throw new IOException("Unable to download Maven wrapper from " + url, exception);
        }
    }
}
