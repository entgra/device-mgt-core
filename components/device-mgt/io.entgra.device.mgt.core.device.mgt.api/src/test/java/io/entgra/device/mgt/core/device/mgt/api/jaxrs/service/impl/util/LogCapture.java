/*
 * Copyright (c) 2018 - 2026, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
 *
 * Entgra (Pvt) Ltd. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util;

import org.apache.commons.logging.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capturing {@link Log} for tests. It is swapped into the static {@code log} field of the classes under test, treats
 * every level as enabled so that DEBUG messages are built and recorded, and records the message text together with
 * the messages of the throwable chain.
 */
public class LogCapture implements Log {

    private final List<String> lines = new ArrayList<>();
    private final Map<Class<?>, Object> originals = new LinkedHashMap<>();

    /**
     * Replaces the static {@code log} field of every given class with this capture.
     */
    public LogCapture install(Class<?>... owners) throws Exception {
        for (Class<?> owner : owners) {
            Field field = owner.getDeclaredField("log");
            field.setAccessible(true);
            Field modifiers = Field.class.getDeclaredField("modifiers");
            modifiers.setAccessible(true);
            modifiers.setInt(field, field.getModifiers() & ~Modifier.FINAL);
            originals.put(owner, field.get(null));
            field.set(null, this);
        }
        return this;
    }

    /**
     * Puts the original loggers back.
     */
    public void restore() throws Exception {
        for (Map.Entry<Class<?>, Object> entry : originals.entrySet()) {
            Field field = entry.getKey().getDeclaredField("log");
            field.setAccessible(true);
            field.set(null, entry.getValue());
        }
        originals.clear();
    }

    public synchronized List<String> lines() {
        return new ArrayList<>(lines);
    }

    public synchronized void clear() {
        lines.clear();
    }

    private synchronized void record(Object message, Throwable t) {
        StringBuilder line = new StringBuilder(String.valueOf(message));
        Throwable current = t;
        while (current != null) {
            line.append(" | ").append(current.getClass().getName()).append(": ").append(current.getMessage());
            current = current.getCause();
        }
        lines.add(line.toString());
    }

    @Override
    public boolean isDebugEnabled() {
        return true;
    }

    @Override
    public boolean isErrorEnabled() {
        return true;
    }

    @Override
    public boolean isFatalEnabled() {
        return true;
    }

    @Override
    public boolean isInfoEnabled() {
        return true;
    }

    @Override
    public boolean isTraceEnabled() {
        return true;
    }

    @Override
    public boolean isWarnEnabled() {
        return true;
    }

    @Override
    public void trace(Object message) {
        record(message, null);
    }

    @Override
    public void trace(Object message, Throwable t) {
        record(message, t);
    }

    @Override
    public void debug(Object message) {
        record(message, null);
    }

    @Override
    public void debug(Object message, Throwable t) {
        record(message, t);
    }

    @Override
    public void info(Object message) {
        record(message, null);
    }

    @Override
    public void info(Object message, Throwable t) {
        record(message, t);
    }

    @Override
    public void warn(Object message) {
        record(message, null);
    }

    @Override
    public void warn(Object message, Throwable t) {
        record(message, t);
    }

    @Override
    public void error(Object message) {
        record(message, null);
    }

    @Override
    public void error(Object message, Throwable t) {
        record(message, t);
    }

    @Override
    public void fatal(Object message) {
        record(message, null);
    }

    @Override
    public void fatal(Object message, Throwable t) {
        record(message, t);
    }
}
