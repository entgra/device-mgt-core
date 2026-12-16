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
 * for every supported database except for the syntax that limits the rows and the expression that trims the serial,
 * which are chosen by the product name of the database. The statement reads the {@code serial} rows of DM_DEVICE_INFO
 * alone, for every device type. The term is the only bound parameter, and the limit is an integer that is written into
 * the statement.
 * <p>
 * Normalization matches Java {@link String#trim()} for the characters that commonly pad serials (space, tab, CR, LF):
 * only leading and trailing characters are removed. Internal tabs stay as tabs, so a search hit can be saved and still
 * match Usage.
 */
public final class DeviceSerialSearchQuery {

    /**
     * The escape character of the LIKE pattern. A character that is not a backslash is used because the meaning of a
     * backslash inside a string literal differs between the supported databases.
     */
    public static final char ESCAPE = '!';

    private DeviceSerialSearchQuery() {
    }

    /**
     * SQL expression that upper-cases a serial after removing leading and trailing space, tab, CR and LF only.
     * Internal whitespace is left unchanged, matching {@link String#trim()} used by Usage.
     */
    static String normalizedSerialExpression(String databaseProductName) {
        String product = databaseProductName == null ? "" : databaseProductName.toLowerCase();
        final String edgeTrimmed;
        if (product.contains("microsoft sql server")) {
            // TRIM(characters FROM string) removes those characters from both ends only (SQL Server 2017+).
            edgeTrimmed = "TRIM(CHAR(9) + CHAR(10) + CHAR(13) + CHAR(32) FROM VALUE_FIELD)";
        } else if (product.contains("postgresql")) {
            edgeTrimmed = "regexp_replace(VALUE_FIELD, '^[' || chr(9) || chr(10) || chr(13) || chr(32) || ']+|' || '[' || chr(9) || chr(10) || chr(13) || chr(32) || ']+$', '', 'g')";
        } else if (product.contains("oracle")) {
            edgeTrimmed = "REGEXP_REPLACE(VALUE_FIELD, '^[' || CHR(9) || CHR(10) || CHR(13) || CHR(32) || ']+|' || '[' || CHR(9) || CHR(10) || CHR(13) || CHR(32) || ']+$', '')";
        } else {
            // H2, MySQL and other engines that support REGEXP_REPLACE: embed the control characters in the pattern.
            String edge = "\t\n\r ";
            edgeTrimmed = "REGEXP_REPLACE(VALUE_FIELD, '^[" + edge + "]+|[" + edge + "]+$', '')";
        }
        return "UPPER(" + edgeTrimmed + ")";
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
        String normalized = normalizedSerialExpression(databaseProductName);
        String selectList = normalized + " AS SERIAL_VALUE";
        String fromWhereOrder = " FROM DM_DEVICE_INFO"
                + " WHERE KEY_FIELD = 'serial' AND VALUE_FIELD IS NOT NULL AND "
                + normalized + " LIKE ? ESCAPE '" + ESCAPE + "' AND " + normalized + " <> 'UNKNOWN'"
                + " ORDER BY SERIAL_VALUE";
        if (product.contains("microsoft sql server")) {
            return "SELECT DISTINCT TOP " + limit + " " + selectList + fromWhereOrder;
        }
        if (product.contains("oracle")) {
            return "SELECT DISTINCT " + selectList + fromWhereOrder + " FETCH FIRST " + limit + " ROWS ONLY";
        }
        return "SELECT DISTINCT " + selectList + fromWhereOrder + " LIMIT " + limit;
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
