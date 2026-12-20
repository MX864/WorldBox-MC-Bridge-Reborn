package local.wbmc;

import java.util.*;

record Bestiary(String id,String name,Rig rig,float width,float height,int coat,int trim,boolean zombie,boolean citizen,Bestiary figure){
    enum Rig {PERSON,BEAST,LOW,BIRD,BUG,SERPENT,FISH,SPIRIT,BLOB,PLANT,HOUSE,SAUCER,SHIP,DRAGON,TITAN}
    private static final Map<String,Bestiary> forms=new HashMap<>();
    private static void add(String n,Rig r,float w,float h,int c,int t){
        forms.put(n,new Bestiary(n,n,r,w,h,c,t,false,false,null));
    }
    static {
        add("human",Rig.PERSON,.65f,1.82f,0x337ca3,0xf3bb87);
        add("elf",Rig.PERSON,.6f,1.94f,0x348255,0xffc894);
        add("orc",Rig.PERSON,.86f,2f,0x883b25,0x77ac4d);
        add("dwarf",Rig.PERSON,.8f,1.48f,0x36536a,0xeba36d);
        add("cold_one",Rig.PERSON,.76f,2.08f,0x397aac,0x96f9ff);
        add("necromancer",Rig.PERSON,.7f,2.1f,0x412965,0xc3bbae);
        add("druid",Rig.PERSON,.7f,1.96f,0x387549,0xb78258);
        add("plague_doctor",Rig.PERSON,.7f,2.05f,0x323545,0xe4d8b1);
        add("white_mage",Rig.PERSON,.7f,2.08f,0xd7e9ef,0xefbc94);
        add("evil_mage",Rig.PERSON,.7f,2.08f,0xa92330,0xe69168);
        add("skeleton",Rig.PERSON,.62f,1.82f,0xdbd1b5,0xeee2c4);
        add("fire_elemental",Rig.PERSON,.85f,2.2f,0xc73416,0xffba23);
        add("demon",Rig.PERSON,.88f,2.15f,0x651729,0xd73828);
        add("angle",Rig.PERSON,.66f,2.04f,0xfff5cd,0xf5c395);
        add("fairy",Rig.PERSON,.38f,.82f,0x50d9b5,0xffc19d);
        add("bandit",Rig.PERSON,.65f,1.8f,0x582c30,0xd39664);
        add("snowman",Rig.PERSON,.92f,1.85f,0xeefaff,0xec622a);
        add("alien",Rig.PERSON,.6f,1.62f,0x60578a,0x8ce392);
        add("liliar",Rig.PERSON,.66f,1.85f,0x598c44,0xf697bf);
        add("garlic_man",Rig.PERSON,.67f,1.78f,0x819f44,0xeee0be);
        add("lemon_man",Rig.PERSON,.7f,1.82f,0x829e38,0xffdf42);
        add("acid_gentleman",Rig.PERSON,.72f,1.9f,0x232b43,0x96f146);
        add("crystal_golem",Rig.PERSON,1.25f,2.62f,0x5b54ab,0x67e6ff);
        add("candy_man",Rig.PERSON,.7f,1.8f,0xda5879,0xffbbbc);
        add("greg",Rig.PERSON,.94f,2.1f,0x624581,0xff8873);
        add("mush_unit",Rig.PERSON,.7f,1.8f,0x905279,0xe8ceac);
        add("tumor_monster_unit",Rig.PERSON,.88f,1.95f,0x93334c,0xf28a86);
        add("assimilator",Rig.PERSON,.8f,2f,0x374766,0x66debc);
        add("fox",Rig.BEAST,.63f,.86f,0xd75a21,0xfff0ca);
        add("buffalo",Rig.BEAST,1.44f,1.8f,0x543124,0xc8955f);
        add("hyena",Rig.BEAST,.8f,1.06f,0xb08753,0x633f2f);
        add("monkey",Rig.BEAST,.55f,.91f,0x80452a,0xe3ad71);
        add("rhino",Rig.BEAST,1.5f,1.87f,0x777683,0xd6d2c5);
        add("dog",Rig.BEAST,.66f,.95f,0xa26837,0xfbe1b0);
        add("wolf",Rig.BEAST,.72f,1.09f,0x778592,0xe3e6e2);
        add("bear",Rig.BEAST,1.52f,1.85f,0x653723,0xc58e59);
        add("rabbit",Rig.BEAST,.42f,.72f,0xc29570,0xffe9cb);
        add("cat",Rig.BEAST,.47f,.68f,0xe49143,0xf7d5a4);
        add("raccoon",Rig.BEAST,.59f,.74f,0x78736c,0x242535);
        add("unicorn",Rig.BEAST,1.22f,2f,0xf6ecff,0xc97de8);
        add("rat",Rig.BEAST,.38f,.42f,0x796c70,0xe49d9f);
        add("sheep",Rig.BEAST,.95f,1.33f,0xece6d7,0x977663);
        add("cow",Rig.BEAST,1.03f,1.49f,0x74452e,0xfbf4d9);
        add("armadillo",Rig.BEAST,.63f,.72f,0x985c43,0xdba373);
        add("alpaca",Rig.BEAST,.84f,1.77f,0xe9c892,0xfff3cd);
        add("capybara",Rig.BEAST,.84f,.97f,0x9e693b,0xcb965e);
        add("goat",Rig.BEAST,.88f,1.27f,0xcdc1ab,0x6c4b3b);
        add("fire_elemental_horse",Rig.BEAST,1.23f,2f,0x4e2333,0xff7315);
        add("mush_animal",Rig.BEAST,.8f,1.08f,0x93467f,0xe3c7ac);
        add("tumor_monster_animal",Rig.BEAST,1f,1.33f,0x913045,0xff8677);
        add("crocodile",Rig.LOW,1f,.86f,0x496336,0xc4bb72);
        add("frog",Rig.LOW,.49f,.5f,0x6aa532,0xf1d477);
        add("turtle",Rig.LOW,.9f,.67f,0x657534,0x86ba51);
        add("seal",Rig.LOW,.88f,.72f,0x8ca0aa,0xdfe9ee);
        add("ostrich",Rig.BIRD,.91f,2.33f,0x343140,0xe3ab86);
        add("chicken",Rig.BIRD,.51f,.83f,0xf7f0dd,0xe93d21);
        add("penguin",Rig.BIRD,.6f,1.01f,0x222f43,0xeef4fa);
        add("scorpion",Rig.BUG,.91f,.72f,0x623546,0xf79130);
        add("crab",Rig.BUG,.85f,.56f,0xd63d22,0xff8d3a);
        add("bee",Rig.BUG,.48f,.43f,0xffb626,0x42252c);
        add("fly",Rig.BUG,.29f,.28f,0x424751,0xc94339);
        add("butterfly",Rig.BUG,.56f,.44f,0x693280,0xff9060);
        add("grasshopper",Rig.BUG,.45f,.4f,0x6ead37,0xb9e14d);
        add("beetle",Rig.BUG,.57f,.42f,0x224268,0x57bac8);
        add("ant_black",Rig.BUG,.32f,.28f,0x302532,0x695966);
        add("ant_green",Rig.BUG,.32f,.28f,0x247235,0x9ed55f);
        add("ant_blue",Rig.BUG,.32f,.28f,0x2f4baa,0x6acfff);
        add("ant_red",Rig.BUG,.32f,.28f,0xb63329,0xff814c);
        add("sand_spider",Rig.BUG,.94f,.63f,0xb47949,0xffc84a);
        add("snake",Rig.SERPENT,.54f,.54f,0x55813e,0xedc44e);
        add("fire_elemental_snake",Rig.SERPENT,.65f,.76f,0xaa2c1d,0xffac19);
        add("worm",Rig.SERPENT,.6f,.56f,0xa85c55,0xf1ac96);
        add("piranha",Rig.FISH,.54f,.45f,0x53667c,0xf14332);
        add("ghost",Rig.SPIRIT,.7f,1.49f,0xbcdedc,0x5e81a2);
        add("jumpy_skull",Rig.SPIRIT,.67f,.73f,0xe9dabb,0x792349);
        add("fire_skull",Rig.SPIRIT,.73f,.94f,0xfbd3a7,0xff521e);
        add("crystal_sword",Rig.SPIRIT,.53f,1.6f,0x61d9fa,0x6a46ac);
        add("god_finger",Rig.SPIRIT,.71f,1.67f,0xe9a570,0xffe2b9);
        add("smore",Rig.BLOB,.66f,.72f,0xefc588,0x633422);
        add("acid_blob",Rig.BLOB,.7f,.73f,0x7ddf2c,0xceff69);
        add("fire_elemental_blob",Rig.BLOB,.83f,.85f,0xef4816,0xffd426);
        add("fire_elemental_slug",Rig.BLOB,.72f,.58f,0xd33811,0xff921c);
        add("lemon_snail",Rig.BLOB,.62f,.67f,0xffce21,0x9cc333);
        add("bioblob",Rig.BLOB,.92f,.92f,0x008e80,0x65ffbb);
        add("flower_bud",Rig.PLANT,.6f,.93f,0x5ea132,0xff6a93);
        add("garl",Rig.PLANT,.62f,.81f,0xeddcbb,0x70af53);
        add("living_plants",Rig.PLANT,1.3f,2.84f,0x865539,0x4b963c);
        add("lil_pumpkin",Rig.PLANT,.7f,.83f,0xf87514,0x4f872d);
        add("living_house",Rig.HOUSE,2.4f,3.2f,0xe4b274,0xa34532);
        add("UFO",Rig.SAUCER,2.6f,1.55f,0x566283,0x5fffd3);
        add("printer",Rig.SAUCER,1.23f,1.37f,0x536074,0xef5472);
        add("boat_fishing",Rig.SHIP,1.56f,1.55f,0x97562d,0xf2deaa);
        add("boat_transport",Rig.SHIP,2.3f,2.67f,0x813e23,0xe5c494);
        add("boat_trading",Rig.SHIP,2.52f,3.1f,0x593a32,0xdc5740);
        add("dragon",Rig.DRAGON,3.65f,4.2f,0xa62725,0xff9724);
        add("crabzilla",Rig.TITAN,.68f,1.78f,0xb33529,0xff6723);
    }
    static Bestiary resolve(String id){
        boolean undead=id.startsWith("zombie_")||id.equals("zombie");
        String n=id.equals("zombie")?"human":id.replaceFirst("^zombie_(animal_)?","");
        boolean civ=n.startsWith("civ_");
        if(civ)n=n.substring(4);
        if(n.startsWith("boat_transport_"))n="boat_transport";
        if(n.startsWith("boat_trading_"))n="boat_trading";
        Bestiary base=forms.get(n);
        if(base==null)return null;
        int trim=base.trim;
        Bestiary figure=null;
        if(base.rig==Rig.SHIP&&id.length()>n.length()){
            Bestiary flag=forms.get(id.substring(n.length()+1));
            if(flag==null||flag.rig==Rig.SHIP)return null;
            trim=flag.coat;figure=flag;
        }
        return new Bestiary(id,n,base.rig,civ?Math.max(.62f,base.width):base.width,
            civ?Math.max(1.34f,base.height):base.height,undead?mix(base.coat,0x507342,55):base.coat,
            undead?mix(trim,0x98c063,60):trim,undead,civ,figure);
    }
    static int mix(int a,int b,int pct){
        int c=0;
        for(int i=0;i<24;i+=8)c|=((((a>>i)&255)*(100-pct)+((b>>i)&255)*pct)/100)<<i;
        return c;
    }
}
