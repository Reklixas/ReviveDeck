package app.revivedeck;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.HashMap;
import java.util.Map;

/**
 * Google's Material Symbols (Apache 2.0, rounded style, the set on fonts.google.com/icons), kept as SVG path data
 * and drawn in code: sharp at any size and almost nothing added to the APK (no PNGs). Only the few icons the app
 * uses itself are built in; the PC sends the others with the layout.
 */
final class Icons {
    private Icons() {}

    private static final Map<String, String> DATA = new HashMap<>();
    private static final Map<String, Path> PARSED = new HashMap<>();
    private static final Matrix MATRIX = new Matrix();
    private static final Path SCALED = new Path();

    static {
        // icons the app itself uses; the PC sends the path data of every other icon the layout names
        Map<String, String> m = DATA;
        m.put("home", "M220-180h150v-220q0-12.8 8.6-21.4Q387.2-430 400-430h160q12.8 0 21.4 8.6Q590-412.8 590-400v220h150v-390L480-765 220-570v390Zm-60 0v-390q0-14.2 6.4-27 6.4-12.8 17.6-21l260-195q15.7-12 35.8-12Q500-825 516-813l260 195q11.2 8.2 17.6 21 6.4 12.8 6.4 27v390q0 24.8-17.6 42.4Q764.8-120 740-120H560q-12.8 0-21.4-8.6Q530-137.2 530-150v-220H430v220q0 12.8-8.6 21.4Q412.8-120 400-120H220q-24.8 0-42.4-17.6Q160-155.2 160-180Zm320-293Z");
        m.put("info", "M504.5-288.6q8.5-8.6 8.5-21.4v-180q0-12.8-8.7-21.4-8.7-8.6-21.5-8.6-12.8 0-21.3 8.6-8.5 8.6-8.5 21.4v180q0 12.8 8.7 21.4 8.7 8.6 21.5 8.6 12.8 0 21.3-8.6Zm-1-314.6q9.5-9.2 9.5-22.8 0-14.4-9.5-24.2-9.5-9.8-23.5-9.8t-23.5 9.8Q447-640.5 447-626q0 13.6 9.5 22.8 9.5 9.2 23.5 9.2t23.5-9.2ZM480.3-80q-82.7 0-155.5-31.5Q252-143 197.5-197.5t-86-127.3Q80-397.7 80-480.5t31.5-155.7Q143-709 197.5-763t127.3-85.5Q397.7-880 480.5-880t155.7 31.5Q709-817 763-763t85.5 127Q880-563 880-480.3q0 82.7-31.5 155.5Q817-252 763-197.7q-54 54.3-127 86Q563-80 480.3-80Zm.2-60Q622-140 721-239.5t99-241Q820-622 721.2-721T480-820q-141 0-240.5 98.8T140-480q0 141 99.5 240.5t241 99.5Zm-.5-340Z");
        m.put("sports_esports", "M147-200q-38 0-59.5-25.5T72-296l48-335q8-53 49.5-91t94.5-38h433q53 0 94.5 38t49.5 91l47 335q6 45-15.5 70.5T813-200q-23 0-39-7.5T747-226L643-330H317L213-226q-11 11-27 18.5t-39 7.5Zm18-64 126-126h378l126 126q5 5 18 9 9 0 13.5-9t2.5-18l-48-339q-5-35-29.5-57T697-700H263q-30 0-54.5 22T179-621l-48 339q-2 9 2.5 18t13.5 9q7 0 18-9Zm563-188q12-12 12-28t-12-28q-12-12-28-12t-28 12q-12 12-12 28t12 28q12 12 28 12t28-12Zm-85-130q12-12 12-28t-12-28q-12-12-28-12t-28 12q-12 12-12 28t12 28q12 12 28 12t28-12ZM480-478Zm-180-42v50q0 11 7 18t18 7q11 0 18-7t7-18v-50h50q11 0 18-7t7-18q0-11-7-18t-18-7h-50v-50q0-11-7-18t-18-7q-11 0-18 7t-7 18v50h-50q-11 0-18 7t-7 18q0 11 7 18t18 7h50Z");
        m.put("desktop_windows", "M420-180v-100H140q-24 0-42-18t-18-42v-440q0-24 18-42t42-18h680q24 0 42 18t18 42v440q0 24-18 42t-42 18H540v100h56q12.8 0 21.4 8.7 8.6 8.7 8.6 21.5 0 12.8-8.6 21.3-8.6 8.5-21.4 8.5H364q-12.8 0-21.4-8.7-8.6-8.7-8.6-21.5 0-12.8 8.6-21.3 8.6-8.5 21.4-8.5h56ZM140-340h680v-440H140v440Zm0 0v-440 440Z");
        m.put("screenshot_monitor", "M720-360H620q-8 0-14 6t-6 14q0 8 6 14t14 6h110q12.8 0 21.4-8.6Q760-337.2 760-350v-110q0-8-6-14t-14-6q-8 0-14 6t-6 14v100ZM240-680h100q8 0 14-6t6-14q0-8-6-14t-14-6H230q-12.8 0-21.4 8.6Q200-702.8 200-690v110q0 8 6 14t14 6q8 0 14-6t6-14v-100ZM140-200q-24 0-42-18t-18-42v-520q0-24 18-42t42-18h680q24 0 42 18t18 42v520q0 24-18 42t-42 18H630v50q0 12.8-8.6 21.4Q612.8-120 600-120H360q-12.8 0-21.4-8.6Q330-137.2 330-150v-50H140Zm0-60h680v-520H140v520Zm0 0v-520 520Z");
        m.put("keyboard", "M140-200q-24 0-42-18.5T80-260v-440q0-24 18-42t42-18h680q24 0 42 18t18 42v440q0 23-18 41.5T820-200H140Zm0-60h680v-440H140v440Zm190-65h300q12.8 0 21.4-8.7 8.6-8.7 8.6-21.5 0-12.8-8.6-21.3-8.6-8.5-21.4-8.5H330q-12.8 0-21.4 8.7-8.6 8.7-8.6 21.5 0 12.8 8.6 21.3 8.6 8.5 21.4 8.5Zm-190 65v-440 440Zm114.5-323.7q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm124 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm123 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm124 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm123 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm-494 125q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm124 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm123 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm124 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Zm123 0q8.5-8.7 8.5-21.5 0-12.8-8.7-21.3-8.7-8.5-21.5-8.5-12.8 0-21.3 8.7-8.5 8.7-8.5 21.5 0 12.8 8.7 21.3 8.7 8.5 21.5 8.5 12.8 0 21.3-8.7Z");
        m.put("language", "M323-111.5Q250-143 196-197t-85-127.5Q80-398 80-482t31-156.5Q142-711 196-765t127-84.5Q396-880 480-880t157 30.5Q710-819 764-765t85 126.5Q880-566 880-482t-31 157.5Q818-251 764-197t-127 85.5Q564-80 480-80t-157-31.5ZM480-138q35-36 58.5-82.5T577-331H384q14 60 37.5 108t58.5 85Zm-85-12q-25-38-43-82t-30-99H172q38 71 88 111.5T395-150Zm171-1q72-23 129.5-69T788-331H639q-13 54-30.5 98T566-151ZM152-391h159q-3-27-3.5-48.5T307-482q0-25 1-44.5t4-43.5H152q-7 24-9.5 43t-2.5 45q0 26 2.5 46.5T152-391Zm221 0h215q4-31 5-50.5t1-40.5q0-20-1-38.5t-5-49.5H373q-4 31-5 49.5t-1 38.5q0 21 1 40.5t5 50.5Zm275 0h160q7-24 9.5-44.5T820-482q0-26-2.5-45t-9.5-43H649q3 35 4 53.5t1 34.5q0 22-1.5 41.5T648-391Zm-10-239h150q-33-69-90.5-115T565-810q25 37 42.5 80T638-630Zm-254 0h194q-11-53-37-102.5T480-820q-32 27-54 71t-42 119Zm-212 0h151q11-54 28-96.5t43-82.5q-75 19-131 64t-91 115Z");
        m.put("text_fields", "M304.5-174.6Q290-189.2 290-210v-490H130q-20.8 0-35.4-14.6Q80-729.2 80-750.1 80-771 94.6-785.5 109.2-800 130-800h420q20.8 0 35.4 14.6Q600-770.8 600-749.9q0 20.9-14.6 35.4Q570.8-700 550-700H390v490q0 20.8-14.6 35.4Q360.8-160 339.9-160q-20.9 0-35.4-14.6Zm360 0Q650-189.2 650-210v-290h-80q-20.8 0-35.4-14.6Q520-529.2 520-550.1q0-20.9 14.6-35.4Q549.2-600 570-600h260q20.8 0 35.4 14.6Q880-570.8 880-549.9q0 20.9-14.6 35.4Q850.8-500 830-500h-80v290q0 20.8-14.6 35.4Q720.8-160 699.9-160q-20.9 0-35.4-14.6Z");
        m.put("apps", "M179-179q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Zm254 0q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Zm254 0q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19ZM179-433q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Zm254 0q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Zm254 0q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19ZM179-687q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Zm254 0q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Zm254 0q-19-19-19-47t19-47q19-19 47-19t47 19q19 19 19 47t-19 47q-19 19-47 19t-47-19Z");
        m.put("lock", "M220-80q-24.8 0-42.4-17.6Q160-115.2 160-140v-434q0-24.8 17.6-42.4Q195.2-634 220-634h70v-96q0-78.8 55.6-134.4Q401.2-920 480.1-920q78.9 0 134.4 55.6Q670-808.9 670-730v96h70q24.8 0 42.4 17.6Q800-598.8 800-574v434q0 24.8-17.6 42.4Q764.8-80 740-80H220Zm0-60h520v-434H220v434Zm314.5-162Q557-324.1 557-355q0-30-22.7-54.5t-54.5-24.5q-31.8 0-54.3 24.5t-22.5 55q0 30.5 22.7 52.5t54.5 22q31.8 0 54.3-22ZM350-634h260v-96q0-54.2-37.9-92.1-37.9-37.9-92-37.9T388-822.1q-38 37.9-38 92.1v96ZM220-140v-434 434Z");
        m.put("desktop_access_disabled", "m140-840 60 60h-60v480h455L49-845q-9-9-8.5-21.5T50-888q9-9 21-9t21 9l748 747q9 9 9 21t-9 21q-9 9-21.5 9T797-99L655-240H540v100h56q12.8 0 21.4 8.7 8.6 8.7 8.6 21.5 0 12.8-8.6 21.3Q608.8-80 596-80H364q-12.8 0-21.4-8.7-8.6-8.7-8.6-21.5 0-12.8 8.6-21.3 8.6-8.5 21.4-8.5h56v-100H140q-24 0-42-18t-18-42v-480q0-24 18.5-42t41.5-18Zm741 60v474q0 15-9.3 22.5t-20.5 7.5q-11.2 0-20.7-7.7-9.5-7.7-9.5-22.3v-474H326q-15 0-22.5-9.3t-7.5-20.5q0-11.2 7.5-20.7T326-840h495q23 0 41.5 18.5T881-780ZM553-512Zm-185-15Z");
        m.put("bedtime", "M484-80q-84 0-157.5-32t-128-86.5Q144-253 112-326.5T80-484q0-132 77.5-238T361-868q17-5 31 5t12 27q-7 88 23.5 169.5T521-522q63 63 145 94t170 24q17-2 26.5 13t4.5 32q-40 125-145.5 202T484-80Zm0-60q100 0 182-57t132-145q-90-8-173-41.5T478.5-480Q415-543 382-625.5T341-797q-88 48-144.5 130.5T140-484q0 143.3 100.3 243.7Q340.7-140 484-140Zm-6-340Z");
        m.put("restart_alt", "M418-126q-111-21-184.5-109T160-439q0-71 30-134t85-107q8-6 19-5.5t19 8.5q10 10 9 23t-13 23q-42 35-65.5 85.5T220-439q0 94 58 163.5T425-186q11 2 18.5 11t7.5 20q0 14-10 22.5t-23 6.5Zm126 0q-13 2-23-6.5T511-155q0-11 7.5-20t18.5-11q90-20 147-89.5T741-439q0-109-75.5-184.5T481-699h-20l39 39q8 8 8 21t-8 21q-9 9-22 9t-21-9l-91-90q-5-5-7-10t-2-11q0-6 2-11t7-10l91-91q8-8 21-8t22 8q8 9 8 22t-8 21l-39 39h20q134 0 227 93.5T801-439q0 116-73 204T544-126Z");
        m.put("power_settings_new", "M480-80q-82 0-155-31.5t-127.5-86Q143-252 111.5-325T80-480q0-75 26-142t72-120q9-11 21-10.5t20 8.5q8 8 10.5 20t-8.5 24q-38 45-59.5 101T140-480q0 141 99.5 240.5T480-140q142 0 241-99.5T820-480q0-63-21-119t-59-101q-11-12-9-24t10-20q8-8 20-8.5t21 10.5q46 53 72 120t26 142q0 82-31.5 155T763-197.5q-54 54.5-127 86T480-80Zm-21.5-368.5Q450-457 450-470v-380q0-13 8.5-21.5T480-880q13 0 21.5 8.5T510-850v380q0 13-8.5 21.5T480-440q-13 0-21.5-8.5Z");
        m.put("skip_previous-fill", "M220-270v-420q0-13 8.5-21.5T250-720q13 0 21.5 8.5T280-690v420q0 13-8.5 21.5T250-240q-13 0-21.5-8.5T220-270Zm473-3L430-455q-7-5-10-11.5t-3-13.5q0-7 3-13.5t10-11.5l263-182q4-3 8-4.5t9-1.5q12 0 21 8t9 22v366q0 14-9 22t-21 8q-5 0-9-1.5t-8-4.5Z");
        m.put("skip_next-fill", "M680-270v-420q0-13 8.5-21.5T710-720q13 0 21.5 8.5T740-690v420q0 13-8.5 21.5T710-240q-13 0-21.5-8.5T680-270Zm-460-27v-366q0-14 9-22t21-8q5 0 9 1.5t8 4.5l263 182q7 5 10 11.5t3 13.5q0 7-3 13.5T530-455L267-273q-4 3-8 4.5t-9 1.5q-12 0-21-8t-9-22Z");
        m.put("play_arrow-fill", "M320-258v-450q0-14 9-22t21-8q4 0 8 1t8 3l354 226q7 5 10.5 11t3.5 14q0 8-3.5 14T720-458L366-232q-4 2-8 3t-8 1q-12 0-21-8t-9-22Z");
        m.put("pause-fill", "M615-200q-24.8 0-42.4-17.6Q555-235.2 555-260v-440q0-24.8 17.6-42.4Q590.2-760 615-760h55q24.8 0 42.4 17.6Q730-724.8 730-700v440q0 24.8-17.6 42.4Q694.8-200 670-200h-55Zm-325 0q-24.8 0-42.4-17.6Q230-235.2 230-260v-440q0-24.8 17.6-42.4Q265.2-760 290-760h55q24.8 0 42.4 17.6Q405-724.8 405-700v440q0 24.8-17.6 42.4Q369.8-200 345-200h-55Z");
        m.put("volume_up-fill", "M780-481q0-94-52.5-169T590-759q-12-5-17-16t0-22q5-12 17.5-16.5t25.5.5q101 41 162.5 131T840-481q0 111-61.5 201T616-149q-13 5-25.5.5T573-165q-5-11 0-22t17-16q85-34 137.5-109T780-481ZM280-360H150q-13 0-21.5-8.5T120-390v-180q0-13 8.5-21.5T150-600h130l149-149q14-14 32.5-6.5T480-728v496q0 20-18.5 27.5T429-211L280-360Zm380-120q0 52-26 94t-73 64q-8 4-14.5-1t-6.5-13v-289q0-8 6.5-13t14.5-1q47 22 73 65t26 94Z");
        m.put("volume_off-fill", "M681-188q-17 12-35.5 22T607-148q-12 5-24.5 0T565-165q-5-11 .5-22t17.5-16q15-5 28.5-12t26.5-17L473-397v165q0 20-18.5 27.5T422-211L273-360H143q-13 0-21.5-8.5T113-390v-180q0-13 8.5-21.5T143-600h126L70-799q-9-9-8.5-21.5T71-842q9-9 21.5-9t21.5 9l721 721q9 9 9 21.5T835-78q-9 9-22 9t-22-9L681-188Zm92-293q0-93-52.5-168.5T583-759q-12-5-17-16t0-22q5-12 17.5-16.5t25.5.5q101 41 162.5 130.5T833-481q0 38-7.5 75T802-334q-8 17-19.5 20.5T760-315q-11-5-16.5-14.5t.5-20.5q15-30 22-63t7-68ZM576-628q38 23 57.5 63.5T653-480v15q0 7-2 15-2 10-11 13t-17-5l-61-61q-5-5-7-10t-2-11v-91q0-9 7.5-13.5t15.5.5Zm-196-57q-5-5-5-11t5-11l42-42q14-14 32.5-6.5T473-728v100q0 10-9.5 13.5T447-618l-67-67Z");
        m.put("music_note-fill", "M286.5-163.5Q243-207 243-270t43.5-106.5Q330-420 393-420q28 0 50.5 8t39.5 22v-420q0-13 8.5-21.5T513-840h174q13 0 21.5 8.5T717-810v75q0 13-8.5 21.5T687-705H543v435q0 63-43.5 106.5T393-120q-63 0-106.5-43.5Z");
        m.put("mic-fill", "M408-453.9q-29-30.9-29-75.1v-251q0-41.7 29.4-70.8Q437.9-880 479.9-880t71.6 29.2Q581-821.7 581-780v251q0 44.2-29 75.1Q523-423 480-423t-72-30.9ZM450-150v-106q-96-11-166.5-77.5T202-498q-2-12.8 6.6-21.9 8.6-9.1 21.5-9.1 12.9 0 21.4 9t10.5 22q12 81 74.7 132.5Q399.4-314 479.6-314q81.3 0 143.8-51.5T698-498q2-13 10.7-22 8.7-9 21.5-9 12.8 0 21.3 9.1 8.5 9.1 6.5 21.9-11 97-81 164t-167 78v106q0 12.8-8.7 21.4-8.7 8.6-21.5 8.6-12.8 0-21.3-8.6-8.5-8.6-8.5-21.4Z");
        m.put("mic_off-fill", "M658-381q-10-8-11-20t7-22q11-17 18-36t10-39q2-13 10.5-22t21.5-9q13 0 21.5 9t6.5 22q-4 30-14 59t-28 54q-8 10-20 11t-22-7ZM514-532 381-666q-8-8-13-19.5t-5-23.5v-70q0-42 29.5-71.5T464-880q42 0 71.5 29.5T565-779v225q0 20-18.5 28t-32.5-6Zm-80 382v-106q-96-11-166.5-77.5T186-498q-2-13 6.5-22t21.5-9q13 0 21.5 9t10.5 22q12 81 74.5 132.5T464-314q39 0 73.5-12.5T601-361l43 43q-31 26-69 41.5T494-256v106q0 13-8.5 21.5T464-120q-13 0-21.5-8.5T434-150Zm378 76L55-831q-8-8-8-19t8-19q8-8 19-8t19 8l757 757q8 8 8 19t-8 19q-8 8-19 8t-19-8Z");
        m.put("close", "M480-438 270-228q-9 9-21 9t-21-9q-9-9-9-21t9-21l210-210-210-210q-9-9-9-21t9-21q9-9 21-9t21 9l210 210 210-210q9-9 21-9t21 9q9 9 9 21t-9 21L522-480l210 210q9 9 9 21t-9 21q-9 9-21 9t-21-9L480-438Z");
        m.put("shuffle", "M606-160q-13 0-21.5-8.5T576-190q0-13 8.5-21.5T606-220h90L543-372q-9-9-9-21t9-21q9-9 21.5-9.5T586-415l154 153v-91q0-13 8.5-21.5T770-383q13 0 21.5 8.5T800-353v163q0 13-8.5 21.5T770-160H606Zm-436-10q-9-9-9-21t9-21l528-528h-92q-13 0-21.5-8.5T576-770q0-13 8.5-21.5T606-800h164q13 0 21.5 8.5T800-770v163q0 13-8.5 21.5T770-577q-13 0-21.5-8.5T740-607v-90L212-169q-9 9-21 8.5t-21-9.5Zm-1-579q-9-9-9-21.5t9-21.5q9-9 21-9t21 9l205 205q9 9 9.5 21t-8.5 21q-9 9-21.5 9t-21.5-9L169-749Z");
        m.put("favorite", "M458.2-144Q447-148 439-156l-53-49Q262-320 171-424.5T80-643q0-90.2 60.5-150.6Q201-854 290-854q51 0 101 24.5t89 80.5q44-56 91-80.5t99-24.5q89 0 149.5 60.4Q880-733.1 880-643q0 114-91 218.5T574-205l-53 49q-8.2 8.4-19.1 12.2Q491-140 480.2-140q-10.8 0-22-4ZM454-683q-27-49-71-80t-93-31q-66 0-108 42.5t-42 108.9q0 57.6 38.9 121.2 38.9 63.7 93 123.5Q326-338 384-286.5q58 51.5 96 86.5 38-34 96-86t112-112.5q54-60.5 93-124.2T820-643q0-66-42.5-108.5T670-794q-50 0-93.5 30.5T504-683q-5 8-11 11.5t-14 3.5q-8 0-14.5-3.5T454-683Zm26 186Z");
        m.put("check", "m378-332 363-363q9-9 21.5-9t21.5 9q9 9 9 21.5t-9 21.5L399-267q-9 9-21 9t-21-9L175-449q-9-9-8.5-21.5T176-492q9-9 21.5-9t21.5 9l159 160Z");
    }

    /** Path data from the PC (Material Symbols, 960 × 960 box). */
    static void put(String name, String pathData) {
        if (name == null || pathData == null || pathData.equals(DATA.get(name))) return;
        DATA.put(name, pathData);
        PARSED.remove(name);
    }

    static boolean has(String name) { return name != null && DATA.containsKey(name); }

    /** Draws icon {@code name} centred at (cx, cy), {@code size} px wide, with the paint's colour. */
    static void draw(Canvas c, String name, float cx, float cy, float size, Paint paint) {
        Path p = path(name);
        if (p == null) return;
        // Material Symbols are drawn in a 960-unit box whose top is at y = -960
        float scale = size / 960f;
        MATRIX.setTranslate(0, 960);
        MATRIX.postScale(scale, scale);
        MATRIX.postTranslate(cx - size / 2, cy - size / 2);
        SCALED.reset();
        p.transform(MATRIX, SCALED);
        Paint.Style old = paint.getStyle();
        paint.setStyle(Paint.Style.FILL);
        c.drawPath(SCALED, paint);
        paint.setStyle(old);
    }

    private static Path path(String name) {
        Path p = PARSED.get(name);
        if (p != null) return p;
        String d = DATA.get(name);
        if (d == null) return null;
        try { p = Svg.parse(d); } catch (Exception e) { p = new Path(); }
        PARSED.put(name, p);
        return p;
    }

    /** A small SVG path-data reader: M L H V C S Q T A Z, absolute and relative. */
    static final class Svg {
        private final String s;
        private int i;

        private Svg(String s) { this.s = s; }

        static Path parse(String d) {
            Svg r = new Svg(d);
            Path p = new Path();
            p.setFillType(Path.FillType.WINDING);
            float x = 0, y = 0, startX = 0, startY = 0, ctrlX = 0, ctrlY = 0;
            char cmd = 'M', prev = ' ';
            while (true) {
                r.skip();
                if (r.i >= r.s.length()) break;
                char ch = r.s.charAt(r.i);
                if (Character.isLetter(ch) && ch != 'e' && ch != 'E') { cmd = ch; r.i++; }
                else if (prev == ' ') break; // numbers before any command
                boolean rel = Character.isLowerCase(cmd);
                float ox = rel ? x : 0, oy = rel ? y : 0;
                char done = cmd;
                switch (Character.toUpperCase(cmd)) {
                    case 'M': {
                        x = ox + r.num(); y = oy + r.num();
                        p.moveTo(x, y);
                        startX = x; startY = y;
                        cmd = rel ? 'l' : 'L'; // further pairs are lines
                        break;
                    }
                    case 'L': x = ox + r.num(); y = oy + r.num(); p.lineTo(x, y); break;
                    case 'H': x = (rel ? x : 0) + r.num(); p.lineTo(x, y); break;
                    case 'V': y = (rel ? y : 0) + r.num(); p.lineTo(x, y); break;
                    case 'C': {
                        float x1 = ox + r.num(), y1 = oy + r.num(), x2 = ox + r.num(), y2 = oy + r.num();
                        x = ox + r.num(); y = oy + r.num();
                        p.cubicTo(x1, y1, x2, y2, x, y);
                        ctrlX = x2; ctrlY = y2;
                        break;
                    }
                    case 'S': {
                        boolean smooth = "CcSs".indexOf(prev) >= 0;
                        float x1 = smooth ? 2 * x - ctrlX : x, y1 = smooth ? 2 * y - ctrlY : y;
                        float x2 = ox + r.num(), y2 = oy + r.num();
                        x = ox + r.num(); y = oy + r.num();
                        p.cubicTo(x1, y1, x2, y2, x, y);
                        ctrlX = x2; ctrlY = y2;
                        break;
                    }
                    case 'Q': {
                        float x1 = ox + r.num(), y1 = oy + r.num();
                        x = ox + r.num(); y = oy + r.num();
                        p.quadTo(x1, y1, x, y);
                        ctrlX = x1; ctrlY = y1;
                        break;
                    }
                    case 'T': {
                        boolean smooth = "QqTt".indexOf(prev) >= 0;
                        float x1 = smooth ? 2 * x - ctrlX : x, y1 = smooth ? 2 * y - ctrlY : y;
                        x = ox + r.num(); y = oy + r.num();
                        p.quadTo(x1, y1, x, y);
                        ctrlX = x1; ctrlY = y1;
                        break;
                    }
                    case 'A': {
                        float rx = r.num(), ry = r.num(), rot = r.num();
                        boolean large = r.flag(), sweep = r.flag();
                        float nx = ox + r.num(), ny = oy + r.num();
                        arc(p, x, y, nx, ny, rx, ry, rot, large, sweep);
                        x = nx; y = ny;
                        break;
                    }
                    case 'Z': {
                        p.close();
                        x = startX; y = startY;
                        break;
                    }
                    default:
                        return p;
                }
                prev = done;
            }
            return p;
        }

        private void skip() {
            while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == ',' || s.charAt(i) == '\n' || s.charAt(i) == '\t')) i++;
        }

        /** A number: "-.5", "1e-3", and "1.5.5" (= 1.5 and .5) as SVG allows. */
        private float num() {
            skip();
            int start = i;
            if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) i++;
            boolean dot = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') i++;
                else if (c == '.' && !dot) { dot = true; i++; }
                else if ((c == 'e' || c == 'E') && i + 1 < s.length() && (Character.isDigit(s.charAt(i + 1)) || s.charAt(i + 1) == '-')) {
                    i += 2;
                    while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
                    break;
                } else break;
            }
            return Float.parseFloat(s.substring(start, i));
        }

        /** Arc flags are one digit and may be written without spaces ("a1 1 0 01.5.5"). */
        private boolean flag() {
            skip();
            return s.charAt(i++) == '1';
        }

        /** SVG endpoint arc → centre form → cubic Béziers of at most 90° each. */
        private static void arc(Path p, float x0, float y0, float x, float y, float rx, float ry, float angle, boolean large, boolean sweep) {
            if (rx == 0 || ry == 0) { p.lineTo(x, y); return; }
            double phi = Math.toRadians(angle % 360), cos = Math.cos(phi), sin = Math.sin(phi);
            double dx = (x0 - x) / 2.0, dy = (y0 - y) / 2.0;
            double x1 = cos * dx + sin * dy, y1 = -sin * dx + cos * dy;
            double arx = Math.abs(rx), ary = Math.abs(ry);
            double lambda = (x1 * x1) / (arx * arx) + (y1 * y1) / (ary * ary);
            if (lambda > 1) { arx *= Math.sqrt(lambda); ary *= Math.sqrt(lambda); }
            double num = arx * arx * ary * ary - arx * arx * y1 * y1 - ary * ary * x1 * x1;
            double den = arx * arx * y1 * y1 + ary * ary * x1 * x1;
            double co = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, num / den));
            double cx1 = co * arx * y1 / ary, cy1 = co * -ary * x1 / arx;
            double cx = cos * cx1 - sin * cy1 + (x0 + x) / 2.0, cy = sin * cx1 + cos * cy1 + (y0 + y) / 2.0;
            double theta = Math.atan2((y1 - cy1) / ary, (x1 - cx1) / arx);
            double delta = Math.atan2((-y1 - cy1) / ary, (-x1 - cx1) / arx) - theta;
            if (sweep && delta < 0) delta += 2 * Math.PI;
            else if (!sweep && delta > 0) delta -= 2 * Math.PI;
            int segs = Math.max(1, (int) Math.ceil(Math.abs(delta) / (Math.PI / 2)));
            double step = delta / segs, t = 4.0 / 3 * Math.tan(step / 4);
            for (int k = 0; k < segs; k++) {
                double a1 = theta + k * step, a2 = a1 + step;
                double c1 = Math.cos(a1), s1 = Math.sin(a1), c2 = Math.cos(a2), s2 = Math.sin(a2);
                double ex1 = c1 - t * s1, ey1 = s1 + t * c1, ex2 = c2 + t * s2, ey2 = s2 - t * c2;
                p.cubicTo(
                        (float) (cx + arx * cos * ex1 - ary * sin * ey1), (float) (cy + arx * sin * ex1 + ary * cos * ey1),
                        (float) (cx + arx * cos * ex2 - ary * sin * ey2), (float) (cy + arx * sin * ex2 + ary * cos * ey2),
                        (float) (cx + arx * cos * c2 - ary * sin * s2), (float) (cy + arx * sin * c2 + ary * cos * s2));
            }
        }
    }
}
