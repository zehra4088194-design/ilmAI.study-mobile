package study.ilmai.mobile;

/** Search and launch data shared by Explore, offline mode and the space lab. */
enum SpaceTopic {
    GALAXY(7,"Galaxy View","Milky Way · spiral arms and orbital speed","galaxy rotation galaxies stars galaxy view کہکشاں"),
    FABRIC(8,"Space Fabric","Gravity · bend the spacetime grid","space-time space time curvature gravity well relativity کشش ثقل زمان و مکان"),
    ROCKET(2,"Rocket Design","Change mass and engine performance","rocket science launch propulsion thrust fuel rocket design راکٹ"),
    ORBIT(0,"Earth orbit","Altitude, speed and period","satellite orbit زمین مدار"),
    TRANSFER(1,"Hohmann transfer","Plan a flight to another planet","orbital transfer mars trajectory"),
    TIME(3,"Relativity · time dilation","Compare Earth and spaceship clocks","speed of light einstein"),
    HOLE(4,"Black holes","Mass and the event horizon","blackhole schwarzschild بلیک ہول"),
    EXOPLANET(5,"Exoplanet irradiation","Starlight at a distant planet","solar flux luminosity"),
    TELESCOPE(6,"Telescope resolution","Aperture, wavelength and diffraction","optics telescope دوربین");

    final int index;
    final String title, detail, keywords;
    SpaceTopic(int index,String title,String detail,String aliases){
        this.index=index;this.title=title;this.detail=detail;
        keywords=title+" "+detail+" "+aliases+" space 3d lab experiment";
    }
    static String normalize(String text){
        return text.toLowerCase(java.util.Locale.ROOT).replace("voygar","voyager").replace("voyger","voyager")
            .replace("voyagr","voyager").replace("وائجر","voyager").replace("وایجر","voyager")
            .replace("۱","1").replace("۲","2").replaceAll("voyager([12])","voyager $1").replaceAll("[^\\p{L}\\p{M}\\p{N}]+"," ").trim();
    }
    boolean matches(String search){
        return Rules.matchesQuery(keywords,search.replace('-',' '));
    }
    static SpaceTopic at(int index){
        for(SpaceTopic t:values())if(t.index==index)return t;
        throw new IllegalArgumentException("Unknown space experiment");
    }
}
