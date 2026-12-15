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

package io.entgra.device.mgt.core.device.mgt.core.billing;

/**
 * Builds the statement of the serial search of the billing administration (ticket 21636). The statement is written once
 * for every supported database except for the syntax that limits the rows, which is chosen by the product name of the
 * database. The statement reads the {@code serial} rows of DM_DEVICE_INFO alone, for every device type. The term is the
 * only bound parameter, and the limit is an integer that is written into the statement.
 */
public final class DeviceSerialSearchQuery {

    /**
     * The escape character of the LIKE pattern. A character that is not a backslash is used because the meaning of a
     * backslash inside a string literal differs between the supported databases.
     */
    public static final char ESCAPE = '!';

    private static final String NORMALIZED_SERIAL = "UPPER(LTRIM(RTRIM(VALUE_FIELD)))";
    private static final String SELECT_LIST = NORMALIZED_SERIAL + " AS SERIAL_VALUE";
    private static final String FROM_WHERE_ORDER = " FROM DM_DEVICE_INFO"
            + " WHERE KEY_FIELD = 'serial' AND VALUE_FIELD IS NOT NULL AND "
            + NORMALIZED_SERIAL + " LIKE ? ESCAPE '" + ESCAPE + "' AND " + NORMALIZED_SERIAL + " <> 'UNKNOWN'"
            + " ORDER BY SERIAL_VALUE";

    private DeviceSerialSearchQuery() {
    }

    /**
     * Builds the statement for a database. Its only parameter is the escaped term.
     *
     * @param databaseProductName the product name reported by the database driver
     * @param limit               the maximum number of distinct serials
     * @return the statement
     */
    public static String build(String databaseProductName, int limit) {
        String product = databaseProductName == null ? "" : databaseProductName.toLowerCase();
        if (product.contains("microsoft sql server")) {
            return "SELECT DISTINCT TOP " + limit + " " + SELECT_LIST + FROM_WHERE_ORDER;
        }
        if (product.contains("oracle")) {
            return "SELECT DISTINCT " + SELECT_LIST + FROM_WHERE_ORDER + " FETCH FIRST " + limit + " ROWS ONLY";
        }
        return "SELECT DISTINCT " + SELECT_LIST + FROM_WHERE_ORDER + " LIMIT " + limit;
    }

    /**
     * Turns a term into a LIKE pattern that matches the term literally at the start of a serial.
     *
     * @param term the term
     * @return the pattern
     */
    public static String toPrefixPattern(String term) {
        StringBuilder pattern = new StringBuilder(term.length() + 8);
        for (int i = 0; i < term.length(); i++) {
            char c = term.charAt(i);
            if (c == ESCAPE || c == '%' || c == '_' || c == '[') {
                pattern.append(ESCAPE);
            }
            pattern.append(c);
        }
        return pattern.append('%').toString();
    }
}
