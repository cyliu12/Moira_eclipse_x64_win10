package csharp.moira;

import org.athomeprojects.base.ChartMode;
import org.athomeprojects.base.DataEntry;
import org.athomeprojects.base.Resource;
import org.athomeprojects.base.BaseCalendar;
import org.athomeprojects.base.Calculate;
import org.athomeprojects.base.DiagramTip;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Opt-in scenario driver used from Launch.java after Moira.run().
 * It uses the existing ChartTab calculation flow; it never reads SWT drawing
 * state.  Edit the explicit input values in Launch.java before running.
 */
public final class LaunchRegressionScenarios {
    private static DataEntry firstPerson;

    private LaunchRegressionScenarios() {
    }

    public static DataEntry createPerson(String name, boolean sex,
            String country, String city, String zone, int[] birth, int[] now) {
        DataEntry entry = new DataEntry();
        entry.setName(name);
        entry.setSex(sex);
        entry.setCountry(country);
        entry.setCity(city);
        entry.setZone(zone);
        entry.setBirthDay(birth);
        entry.setNowDay(now);
        return entry;
    }

    /** Seeds A's exact identity and chart inputs before the initial Moira.run(). */
    public static void initializeFirstPerson(DataEntry person) {
        if (person == null || !hasDate(person.getBirthDay())
                || !hasDate(person.getNowDay()))
            throw new IllegalArgumentException("Person A must have complete birth and now dates.");
        ChartTab chart = Moira.getChart();
        ChartMode.setAstroMode(ChartMode.NATAL_MODE);
        chart.getSpinner().setName(person.getCountry(), person.getCity(),
                person.getZone());
        chart.setBirthDate(person.getBirthDay());
        chart.setNowDate(person.getNowDay());
        ChartTab.CacheEntry natal = chart.getCacheEntry();
        natal.save(true);
        natal.saveNameSex(person);
        firstPerson = copyDataEntry(person);
    }

    /** Export the already calculated natal/traditional chart. */
    public static void exportCurrent(JavaRegressionExport.GroupedFixtures output,
            String fixtureId)
            throws Exception {
        output.addCurrent("natal", fixtureId,
                "Natal reference chart from the supplied person A input.", null);
        firstPerson = copyDataEntry(Moira.mri.result.birth);
    }

    public static void exportSolarReturn(JavaRegressionExport.GroupedFixtures output,
            int returnYear)
            throws Exception {
        prepareAstro();
        if (firstPerson == null || firstPerson.getBirthDay() == null)
            throw new IllegalStateException("Export the natal-a fixture before Solar Return.");

        ChartTab chart = Moira.getChart();
        restoreFirstPerson(chart);
        int[] date = firstPerson.getBirthDay();
        if (returnYear <= date[0])
            throw new IllegalArgumentException("Java could not calculate solar return for " + returnYear);
        date[0] = returnYear;
        date[1] = date[2] = 1;
        date[3] = date[4] = 0;
        InjLocationSpinner location = chart.getSpinner();
        date = chart.getData().getDateAtSunPos(-1.0,
                location.getCountryName(), location.getCityName(),
                location.getZoneName(), date, true, false);
        if (date == null)
            throw new IllegalArgumentException("Java could not find solar return for " + returnYear);
        chart.setBirthDate(date);
        chart.setNowDate(firstPerson.getNowDay());
        ChartMode.setAstroMode(ChartMode.SOLAR_RETURN_MODE);
        computeForRegressionExport(chart);
        output.addCurrent("solar-return", "solar-return-a-" + returnYear,
                "Solar Return for person A.", null);
    }

    /** returnUt is the lunar-return UT selected from the original Java chart. */
    public static void exportLunarReturn(JavaRegressionExport.GroupedFixtures output,
            double returnUt,
            String fixtureId) throws Exception {
        prepareAstro();
        if (firstPerson == null)
            throw new IllegalStateException("Export the natal-a fixture before Lunar Return.");
        if (returnUt == Double.MIN_VALUE)
            throw new IllegalArgumentException("Java rejected lunar return UT " + returnUt);
        ChartTab chart = Moira.getChart();
        restoreFirstPerson(chart);
        InjLocationSpinner location = chart.getSpinner();
        int[] date = new int[5];
        Calculate.getDateFromJulianDayUT(returnUt, date);
        chart.getData().updateLocation(location.getCityName(), location.getCountryName());
        BaseCalendar.addZoneOffset(location.getZoneName(), date, 0, true);
        chart.setBirthDate(date);
        chart.setNowDate(firstPerson.getNowDay());
        ChartMode.setAstroMode(ChartMode.LUNAR_RETURN_MODE);
        computeForRegressionExport(chart);
        output.addCurrent("lunar-return", fixtureId,
                "Lunar Return for person A using the supplied exact UT Julian day.", null);
    }

    public static void exportComparison(JavaRegressionExport.GroupedFixtures output,
            DataEntry other,
            String fixtureId) throws Exception {
        prepareAstro();
        requireFirstAndSecond(other);
        calculateMultiMode(ChartMode.COMPARISON_MODE, other,
                firstPerson.getCountry(), firstPerson.getCity(), firstPerson.getZone());
        output.addCurrent("comparison", fixtureId,
                "Comparison between the supplied A and B birth charts.", other);
    }

    public static void exportRelationship(JavaRegressionExport.GroupedFixtures output,
            DataEntry other,
            String fixtureId) throws Exception {
        prepareAstro();
        requireFirstAndSecond(other);
        calculateMultiMode(ChartMode.RELATIONSHIP_MODE, other,
                firstPerson.getCountry(), firstPerson.getCity(), firstPerson.getZone());
        output.addCurrent("relationship", fixtureId,
                "Relationship chart between the supplied A and B birth charts.", other);
    }

    /** composite_method_index=0: ordinary wrapped midpoint cusps. */
    public static void exportCompositeMidpoint(JavaRegressionExport.GroupedFixtures output,
            DataEntry other,
            String fixtureId) throws Exception {
        prepareAstro();
        requireFirstAndSecond(other);
        Resource.putPrefInt("composite_method_index", 0);
        calculateMultiMode(ChartMode.COMPOSITE_MODE, other,
                firstPerson.getCountry(), firstPerson.getCity(), firstPerson.getZone());
        output.addCurrent("composite", fixtureId,
                "Composite A+B, midpoint houses (composite_method_index=0).", other);
    }

    /** composite_method_index=1: houses calculated at the supplied location. */
    public static void exportCompositeLocation(JavaRegressionExport.GroupedFixtures output,
            DataEntry other,
            String country, String city, String zone, String fixtureId)
            throws Exception {
        prepareAstro();
        requireFirstAndSecond(other);
        Resource.putPrefInt("composite_method_index", 1);
        calculateMultiMode(ChartMode.COMPOSITE_MODE, other, country, city, zone);
        output.addCurrent("composite", fixtureId,
                "Composite A+C, houses at location L (composite_method_index=1).", other);
    }

    private static void prepareAstro() {
        ChartMode.setChartMode(ChartMode.ASTRO_MODE);
        ChartMode.setSingleWheelMode(false);
    }

    /** Export the eight single-person modes from independent copies of A. */
    public static void exportSinglePersonModes(File directory, DataEntry alternate)
            throws Exception {
        requireFirstAndSecond(alternate);
        List<File> exportedFiles = new ArrayList<File>();
        Moira.mri.data.copyToMRI();
        double outerUt = Moira.mri.result.now_ref_ut;
        int[] chartModes = { ChartMode.TRADITIONAL_MODE, ChartMode.SIDEREAL_MODE,
                ChartMode.PICK_MODE };
        String[] chartIds = { "traditional-natal-a", "sidereal-natal-a", "pick-natal-a" };
        for (int i = 0; i < chartModes.length; i++) {
            ChartMode.setChartMode(chartModes[i]);
            ChartMode.setAstroMode(ChartMode.NATAL_MODE);
            ChartMode.setSingleWheelMode(false);
            computeSnapshot(copyDataEntry(firstPerson), copyDataEntry(firstPerson));
            JavaRegressionExport.writeCurrent(directory, chartIds[i]);
            exportedFiles.add(new File(directory, chartIds[i] + ".json"));
        }

        prepareAstro();
        ChartMode.setAstroMode(ChartMode.ALT_NATAL_MODE);
        computeSnapshot(copyDataEntry(firstPerson), copyDataEntry(alternate));
        JavaRegressionExport.writeCurrent(directory, "alt-natal-a", alternate);
        exportedFiles.add(new File(directory, "alt-natal-a.json"));

        int[] astroModes = { ChartMode.TRANSIT_MODE, ChartMode.PRIMARY_DIRECTION_MODE,
                ChartMode.SECONDARY_PROGRESSION_MODE, ChartMode.SOLAR_ARC_MODE };
        String[] astroIds = { "transit-a", "primary-direction-a",
                "secondary-progression-a", "solar-arc-a" };
        for (int i = 0; i < astroModes.length; i++) {
            prepareAstro();
            ChartMode.setAstroMode(astroModes[i]);
            DataEntry outer = copyDataEntry(firstPerson);
            int[] date = new int[5];
            Calculate.getDateFromJulianDayUT(outerUt, date);
            BaseCalendar.addZoneOffset(outer.getZone(), date, 0, true);
            outer.setBirthDay(date);
            computeSnapshot(copyDataEntry(firstPerson), outer);
            JavaRegressionExport.writeCurrent(directory, astroIds[i]);
            exportedFiles.add(new File(directory, astroIds[i] + ".json"));
        }
        System.out.println("Regression export completed: " + exportedFiles.size() + " files");
        System.out.println("Output directory: " + directory.getAbsolutePath());
        for (File file : exportedFiles)
            System.out.println("  " + file.getAbsolutePath());
    }

    private static void computeSnapshot(DataEntry birth, DataEntry now) {
        try {
            String error = Moira.mri.data.compute(birth, now, null, new DiagramTip());
            if (error != null)
                throw new IllegalStateException("ChartData.compute failed: " + error);
        } catch (NullPointerException e) {
            if (!isPostComputeShowDataFailure(e))
                throw e;
        }
    }

    /** Rebuilds only the chart inputs/cache, then invokes the existing core compute method. */
    private static void calculateMultiMode(int mode, DataEntry other,
            String country, String city, String zone) {
        ChartTab chart = Moira.getChart();
        restoreFirstPerson(chart);

        ChartMode.setAstroMode(ChartMode.ALT_NATAL_MODE);
        chart.getSpinner().setName(other.getCountry(), other.getCity(), other.getZone());
        chart.setBirthDate(other.getBirthDay());
        chart.setNowDate(other.getNowDay());
        ChartTab.CacheEntry second = chart.getCacheEntry();
        second.save(true);
        second.saveNameSex(other);

        chart.getSpinner().setName(country, city, zone);
        chart.setBirthDate(firstPerson.getBirthDay());
        chart.setNowDate(firstPerson.getNowDay());
        ChartMode.setAstroMode(mode);
        computeForRegressionExport(chart);
    }

    /**
     * ChartData.compute() completes computeData() before it calls showData().
     * showData() only formats/pushes the result into SWT tabs; those widgets
     * are intentionally not created by the headless Launch runner. Ignore an
     * NPE only when its trace proves it came from that post-compute UI path.
     */
    private static void computeForRegressionExport(ChartTab chart) {
        try {
            chart.compute();
        } catch (NullPointerException e) {
            if (!isPostComputeShowDataFailure(e))
                throw e;
        }
    }

    private static boolean isPostComputeShowDataFailure(NullPointerException e) {
        boolean inShowData = false;
        boolean inDataTab = false;
        StackTraceElement[] trace = e.getStackTrace();
        for (int i = 0; i < trace.length; i++) {
            StackTraceElement frame = trace[i];
            if ("org.athomeprojects.base.ChartData".equals(frame.getClassName())
                    && "showData".equals(frame.getMethodName()))
                inShowData = true;
            if ("csharp.moira.DataTab".equals(frame.getClassName())
                    && "replaceName".equals(frame.getMethodName()))
                inDataTab = true;
        }
        return inShowData && inDataTab;
    }

    private static void restoreFirstPerson(ChartTab chart) {
        requireFirstPerson();
        if (!hasDate(firstPerson.getBirthDay()) || !hasDate(firstPerson.getNowDay()))
            throw new IllegalStateException("Person A must have complete birth and now dates.");
        ChartMode.setAstroMode(ChartMode.NATAL_MODE);
        chart.getSpinner().setName(firstPerson.getCountry(), firstPerson.getCity(),
                firstPerson.getZone());
        chart.setBirthDate(firstPerson.getBirthDay());
        chart.setNowDate(firstPerson.getNowDay());
        ChartTab.CacheEntry natal = chart.getCacheEntry();
        natal.save(true);
        natal.saveNameSex(firstPerson);
    }

    private static DataEntry copyDataEntry(DataEntry source) {
        if (source == null)
            throw new IllegalStateException("Natal calculation did not provide person A input.");
        if (!hasDate(source.getBirthDay()) || !hasDate(source.getNowDay()))
            throw new IllegalStateException("Natal calculation did not preserve complete dates for person A.");
        DataEntry copy = new DataEntry();
        copy.setName(source.getName());
        copy.setSex(source.getSex());
        copy.setCountry(source.getCountry());
        copy.setCity(source.getCity());
        copy.setZone(source.getZone());
        copy.setBirthDay(source.getBirthDay());
        copy.setNowDay(source.getNowDay());
        copy.setMountainPos(source.getMountainPos());
        copy.setOverride(source.getOverride());
        copy.setChoice(source.getChoice());
        copy.setNote(source.getNote(true));
        copy.setSelected(source.getSelected());
        return copy;
    }

    private static void requireFirstPerson() {
        if (firstPerson == null)
            throw new IllegalStateException("Export the natal-a fixture first.");
    }

    private static void requireFirstAndSecond(DataEntry second) {
        requireFirstPerson();
        if (second == null || !hasDate(second.getBirthDay())
                || !hasDate(second.getNowDay()))
            throw new IllegalArgumentException("Person B must have complete birth and now dates.");
    }

    private static boolean hasDate(int[] date) {
        return date != null && date.length >= 5;
    }
}

