package csharp.moira;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.athomeprojects.base.ChartMode;
import org.athomeprojects.base.DataEntry;
import org.athomeprojects.base.Resource;
import org.athomeprojects.base.SearchRecord;

/**
 * Dependency-free, Java-8-compatible exporter for C# MoiraCore regression
 * fixtures.  It deliberately serializes the values copied by
 * ChartData.copyToMRI(), rather than UI strings or pixels.
 *
 * Place this class in the existing csharp.moira package.  Call writeCurrent()
 * only after the desired ChartTab calculation has completed.
 */
public final class JavaRegressionExport {
    private static final String SCHEMA = "MoiraJavaBottomLayerFixture/v1";
    private static final String GROUP_SCHEMA = "MoiraJavaGroupedFixture/v1";

    private JavaRegressionExport() {
    }

    /**
     * Copies the current ChartData state to MRI.result and writes one UTF-8 JSON
     * fixture.  The file is self-contained and can be attached directly to the
     * C# migration task.
     */
    public static void writeCurrent(File file, String fixtureId, String notes)
            throws Exception {
        writeCurrent(file, fixtureId, notes, null);
    }

    public static void writeCurrent(File file, String fixtureId, String notes,
            DataEntry secondPerson) throws Exception {
        String jsonText = serializeCurrent(fixtureId, notes, secondPerson);
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs())
            throw new IllegalStateException("Unable to create output directory: " + parent);

        Writer output = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file), "UTF-8"));
        try {
            output.write(jsonText);
        } finally {
            output.close();
        }
    }

    private static String serializeCurrent(String fixtureId, String notes,
            DataEntry secondPerson) throws Exception {
        if (Moira.mri == null || Moira.mri.data == null)
            throw new IllegalStateException("Run the desired ChartTab calculation before exporting.");
        copyCurrentChartDataToMRI();

        StringWriter output = new StringWriter();
        JsonWriter json = new JsonWriter(output);
        json.beginObject();
        json.name("schema").value(SCHEMA);
        json.name("fixture_id").value(fixtureId);
        json.name("notes").value(notes);
        json.name("generated_utc").value(utcNow());
        json.name("mode");
        json.beginObject();
        json.name("chart_mode").value(ChartMode.getChartMode());
        json.name("astro_mode").value(ChartMode.getAstroMode());
        json.name("single_wheel").value(ChartMode.isSingleWheelMode());
        json.endObject();
        json.name("inputs");
        writeInputs(json, secondPerson);
        json.name("result");
        writePublicResult(json, Moira.mri.result);
        json.endObject();
        return output.toString();
    }

    /** Collects per-scenario snapshots and writes one JSON per test type. */
    public static final class GroupedFixtures {
        private final LinkedHashMap<String, List<String>> fixturesByType =
                new LinkedHashMap<String, List<String>>();
        private final LinkedHashMap<String, List<String>> idsByType =
                new LinkedHashMap<String, List<String>>();

        public void addCurrent(String testType, String fixtureId, String notes,
                DataEntry secondPerson) throws Exception {
            if (testType == null || !testType.matches("[a-z0-9-]+"))
                throw new IllegalArgumentException("Invalid test type: " + testType);
            List<String> fixtures = fixturesByType.get(testType);
            List<String> ids = idsByType.get(testType);
            if (fixtures == null) {
                fixtures = new ArrayList<String>();
                ids = new ArrayList<String>();
                fixturesByType.put(testType, fixtures);
                idsByType.put(testType, ids);
            }
            fixtures.add(serializeCurrent(fixtureId, notes, secondPerson));
            ids.add(fixtureId);
        }

        public void writeAll(File directory) throws Exception {
            if (!directory.exists() && !directory.mkdirs())
                throw new IllegalStateException("Unable to create output directory: " + directory);
            for (Map.Entry<String, List<String>> item : fixturesByType.entrySet()) {
                String testType = item.getKey();
                File file = new File(directory, testType + ".json");
                Writer output = new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(file), "UTF-8"));
                try {
                    JsonWriter json = new JsonWriter(output);
                    json.beginObject();
                    json.name("schema").value(GROUP_SCHEMA);
                    json.name("test_type").value(testType);
                    json.name("group_count").value(item.getValue().size());
                    json.name("groups");
                    json.beginArray();
                    for (String fixtureJson : item.getValue())
                        json.rawValue(fixtureJson);
                    json.endArray();
                    json.endObject();
                } finally {
                    output.close();
                }
                StringBuilder summary = new StringBuilder();
                List<String> ids = idsByType.get(testType);
                for (int i = 0; i < ids.size(); i++) {
                    if (i > 0)
                        summary.append(", ");
                    summary.append(ids.get(i));
                }
                System.out.println("[OK] " + file.getAbsolutePath() + " ("
                        + item.getValue().size() + " group(s): " + summary + ")");
            }
        }
    }

    /** Convenience overload for the usual regression-export directory. */
    public static void writeCurrent(File directory, String fixtureId)
            throws Exception {
        writeCurrent(new File(directory, fixtureId + ".json"), fixtureId,
                "Exported from Java ChartData.copyToMRI().");
    }

    public static void writeCurrent(File directory, String fixtureId,
            DataEntry secondPerson) throws Exception {
        writeCurrent(new File(directory, fixtureId + ".json"), fixtureId,
                "Exported from Java ChartData.copyToMRI().", secondPerson);
    }

    private static void writeInputs(JsonWriter json, DataEntry secondPerson)
            throws Exception {
        json.beginObject();
        json.name("birth_input");
        writeDataEntry(json, Moira.mri.result.birth);
        json.name("now_input");
        writeDataEntry(json, Moira.mri.result.now);
        if (secondPerson != null) {
            json.name("second_person_input");
            writeDataEntry(json, secondPerson);
        }
        json.name("current_location");
        writeDataEntry(json, Moira.mri.result.cur_loc);
        json.name("birth_base_time").value(Moira.mri.result.birth_base_time);
        json.name("now_base_time").value(Moira.mri.result.now_base_time);
        json.name("birth_ref_ut").number(Moira.mri.result.birth_ref_ut);
        // These preferences select branches that materially affect the
        // multi-person and traditional calculation results.  Values are
        // exported alongside the fixture so Core never has to infer them.
        json.name("calculation_preferences");
        json.beginObject();
        String[] preferences = { "house_mode", "pick_house_mode", "adjust_mode",
                "pick_adjust_mode", "pick_sidereal_mode", "astro_sidereal_index",
                "astro_system_mode", "house_system_index", "pick_house_system_index",
                "composite_method_index", "true_as_north", "start_at_winter_solstice",
                "astro_sign_display_sort", "quick_azimuth", "true_north", "align_north",
                "mountain_mode", "topocentric", "altitude", "day_night_by_time",
                "use_equator", "switch_day_at_11_pm", "ten_god_mode", "main_mountain",
                "show_aspects_set", "show_gauquelin_set", "show_fixstar_set",
                "show_horiz_set", "show_compass" };
        for (String preference : preferences)
            writePreference(json, preference);
        writeEffectiveIntegerPreference(json, "longitude_adjust");
        writeEffectiveDoublePreference(json, "primary_advance");
        writeEffectiveDoublePreference(json, "secondary_advance");
        writeResourceString(json, "house_system_char");
        writeResourceString(json, "ayanamsha_base_date");
        writeResourceString(json, "ayanamsha_base_degree");
        json.name("simplified").value(Resource.isSimplified());
        json.endObject();
        json.endObject();
    }

    /**
     * ChartData.copyToMRI() unconditionally calls toString() on the traditional
     * good/bad rule lists, although astrology modes intentionally leave them
     * null. Supply temporary empty lists for that copy, then restore ChartData.
     */
    private static void copyCurrentChartDataToMRI() throws Exception {
        Object chartData = Moira.mri.data;
        Field goodStylesField = chartData.getClass().getDeclaredField("good_styles");
        Field badStylesField = chartData.getClass().getDeclaredField("bad_styles");
        goodStylesField.setAccessible(true);
        badStylesField.setAccessible(true);

        Object originalGoodStyles = goodStylesField.get(chartData);
        Object originalBadStyles = badStylesField.get(chartData);
        if (originalGoodStyles == null)
            goodStylesField.set(chartData, new LinkedList());
        if (originalBadStyles == null)
            badStylesField.set(chartData, new LinkedList());
        try {
            Moira.mri.data.copyToMRI();
        } finally {
            goodStylesField.set(chartData, originalGoodStyles);
            badStylesField.set(chartData, originalBadStyles);
        }
    }

    private static void writePreference(JsonWriter json, String name)
            throws Exception {
        json.name(name);
        json.beginObject();
        json.name("present").value(Resource.hasPrefInt(name));
        json.name("value").value(Resource.getPrefInt(name));
        json.endObject();
    }

    private static void writeEffectiveIntegerPreference(JsonWriter json, String name)
            throws Exception {
        json.name(name);
        json.beginObject();
        json.name("present").value(Resource.hasPrefInt(name) || Resource.hasKey(name));
        json.name("value").value(Resource.getPrefInt(name));
        json.endObject();
    }

    private static void writeEffectiveDoublePreference(JsonWriter json, String name)
            throws Exception {
        json.name(name);
        json.beginObject();
        json.name("present").value(Resource.hasPrefDouble(name) || Resource.hasKey(name));
        json.name("value").number(Resource.getPrefDouble(name));
        json.endObject();
    }

    private static void writeResourceString(JsonWriter json, String name) throws Exception {
        json.name(name);
        json.beginObject();
        boolean present = Resource.hasKey(name);
        json.name("present").value(present);
        json.name("value").value(present ? Resource.getString(name) : null);
        json.endObject();
    }

    private static void writePublicResult(JsonWriter json, PublicChartData result)
            throws Exception {
        json.beginObject();
        Field[] fields = PublicChartData.class.getFields();
        Arrays.sort(fields, new Comparator<Field>() {
            public int compare(Field left, Field right) {
                return left.getName().compareTo(right.getName());
            }
        });

        IdentityHashMap<Object, Boolean> visiting = new IdentityHashMap<Object, Boolean>();
        for (Field field : fields) {
            if (Modifier.isStatic(field.getModifiers()))
                continue;
            json.name(field.getName());
            writeValue(json, field.get(result), visiting);
        }
        json.endObject();
    }

    private static void writeValue(JsonWriter json, Object value,
            IdentityHashMap<Object, Boolean> visiting) throws Exception {
        if (value == null) {
            json.nullValue();
        } else if (value instanceof String || value instanceof Character) {
            json.value(String.valueOf(value));
        } else if (value instanceof Boolean) {
            json.value(((Boolean) value).booleanValue());
        } else if (value instanceof Number) {
            json.number((Number) value);
        } else if (value instanceof DataEntry) {
            writeDataEntry(json, (DataEntry) value);
        } else if (value instanceof SearchRecord) {
            SearchRecord record = (SearchRecord) value;
            json.beginObject();
            json.name("time").number(record.getTime());
            json.name("data").value(record.getData());
            json.name("type").value(record.getType());
            json.endObject();
        } else if (value instanceof Calendar) {
            Calendar calendar = (Calendar) value;
            json.beginObject();
            json.name("epoch_millis").number(Long.valueOf(calendar.getTimeInMillis()));
            json.name("zone").value(calendar.getTimeZone().getID());
            json.endObject();
        } else if (value instanceof Date) {
            json.number(Long.valueOf(((Date) value).getTime()));
        } else if (value.getClass().isArray()) {
            if (visiting.put(value, Boolean.TRUE) != null) {
                json.value("<cyclic-array>");
                return;
            }
            json.beginArray();
            int length = Array.getLength(value);
            for (int i = 0; i < length; i++)
                writeValue(json, Array.get(value, i), visiting);
            json.endArray();
            visiting.remove(value);
        } else if (value instanceof Map) {
            writeMap(json, (Map) value, visiting);
        } else if (value instanceof Collection) {
            if (visiting.put(value, Boolean.TRUE) != null) {
                json.value("<cyclic-collection>");
                return;
            }
            json.beginArray();
            for (Object item : (Collection) value)
                writeValue(json, item, visiting);
            json.endArray();
            visiting.remove(value);
        } else {
            // Working objects such as Calculate are intentionally not expanded.
            // Their stable calculation output is already in the public fields.
            json.beginObject();
            json.name("omitted_java_type").value(value.getClass().getName());
            json.endObject();
        }
    }

    private static void writeMap(JsonWriter json, Map map,
            IdentityHashMap<Object, Boolean> visiting) throws Exception {
        Object[] keys = map.keySet().toArray();
        Arrays.sort(keys, new Comparator<Object>() {
            public int compare(Object left, Object right) {
                return String.valueOf(left).compareTo(String.valueOf(right));
            }
        });
        json.beginObject();
        for (int i = 0; i < keys.length; i++) {
            Object key = keys[i];
            json.name(String.valueOf(key));
            writeValue(json, map.get(key), visiting);
        }
        json.endObject();
    }

    private static void writeDataEntry(JsonWriter json, DataEntry entry)
            throws Exception {
        if (entry == null) {
            json.nullValue();
            return;
        }
        json.beginObject();
        json.name("name").value(entry.getName());
        json.name("sex").value(entry.getSex());
        json.name("country").value(entry.getCountry());
        json.name("city").value(entry.getCity());
        json.name("zone").value(entry.getZone());
        json.name("birth_day");
        writeValue(json, entry.getBirthDay(), new IdentityHashMap<Object, Boolean>());
        json.name("now_day");
        writeValue(json, entry.getNowDay(), new IdentityHashMap<Object, Boolean>());
        json.name("mountain_pos").value(entry.getMountainPos());
        json.name("override").value(entry.getOverride());
        json.name("choice").value(entry.getChoice());
        json.name("note").value(entry.getNote(true));
        json.name("selected").value(entry.getSelected());
        json.endObject();
    }

    private static String utcNow() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date());
    }

    private static final class JsonWriter {
        private final Writer writer;
        private boolean needsComma;

        JsonWriter(Writer writer) {
            this.writer = writer;
        }

        void beginObject() throws Exception { beforeValue(); writer.write('{'); needsComma = false; }
        void endObject() throws Exception { writer.write('}'); needsComma = true; }
        void beginArray() throws Exception { beforeValue(); writer.write('['); needsComma = false; }
        void endArray() throws Exception { writer.write(']'); needsComma = true; }
        JsonWriter name(String name) throws Exception { if (needsComma) writer.write(','); string(name); writer.write(':'); needsComma = false; return this; }
        void nullValue() throws Exception { beforeValue(); writer.write("null"); }
        void rawValue(String json) throws Exception { beforeValue(); writer.write(json); }
        void value(String value) throws Exception { if (value == null) nullValue(); else { beforeValue(); string(value); } }
        void value(boolean value) throws Exception { beforeValue(); writer.write(value ? "true" : "false"); }
        void value(int value) throws Exception { number(Integer.valueOf(value)); }
        void value(long value) throws Exception { number(Long.valueOf(value)); }
        void value(float value) throws Exception { number(Float.valueOf(value)); }
        void value(double value) throws Exception { number(Double.valueOf(value)); }
        void number(Number value) throws Exception {
            if (value == null) { nullValue(); return; }
            if (value instanceof Double && !Double.isFinite(((Double) value).doubleValue())) { value(String.valueOf(value)); return; }
            if (value instanceof Float && !Float.isFinite(((Float) value).floatValue())) { value(String.valueOf(value)); return; }
            beforeValue(); writer.write(String.valueOf(value));
        }
        private void beforeValue() throws Exception { if (needsComma) writer.write(','); needsComma = true; }
        private void string(String value) throws Exception {
            writer.write('"');
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                case '"': writer.write("\\\""); break;
                case '\\': writer.write("\\\\"); break;
                case '\b': writer.write("\\b"); break;
                case '\f': writer.write("\\f"); break;
                case '\n': writer.write("\\n"); break;
                case '\r': writer.write("\\r"); break;
                case '\t': writer.write("\\t"); break;
                default:
                    if (c < 0x20) writer.write(String.format("\\u%04x", Integer.valueOf(c)));
                    else writer.write(c);
                }
            }
            writer.write('"');
        }
    }
}
