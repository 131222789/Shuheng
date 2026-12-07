package org.calibreport.probe;

import java.util.*;

/** In-process, platform-neutral registry. Only the active tab owns a renderer. */
final class ReadingSessions {
    static final class Tab {
        final String key, title;
        final boolean legacy;
        Tab(String key,String title,boolean legacy){this.key=key;this.title=title;this.legacy=legacy;}
    }
    private final LinkedHashMap<String,Tab> tabs=new LinkedHashMap<>();
    private String active;
    void activate(String key,String title,boolean legacy){
        Objects.requireNonNull(key);Objects.requireNonNull(title);
        tabs.put(key,new Tab(key,title,legacy));active=key;
    }
    Tab get(String key){return tabs.get(key);}
    String active(){return active;}
    int size(){return tabs.size();}
    List<Tab> list(){return new ArrayList<>(tabs.values());}
    void rename(String key,String title){Tab t=tabs.get(key);if(t!=null)tabs.put(key,new Tab(key,title,t.legacy));}
    void remove(String key){
        if(!tabs.containsKey(key))return;
        List<String> order=new ArrayList<>(tabs.keySet());int at=order.indexOf(key);
        tabs.remove(key);
        if(Objects.equals(active,key))active=tabs.isEmpty()?null:order.get(at+1<order.size()?at+1:at-1);
    }
    boolean move(String key,int delta){
        List<Tab> order=list();int index=-1;for(int i=0;i<order.size();i++)if(order.get(i).key.equals(key)){index=i;break;}
        if(index<0||(delta!=1&&delta!=-1)||index+delta<0||index+delta>=order.size())return false;
        Collections.swap(order,index,index+delta);tabs.clear();for(Tab t:order)tabs.put(t.key,t);return true;
    }
    List<String> others(String keep){List<String> keys=new ArrayList<>();if(!tabs.containsKey(keep))return keys;for(String key:tabs.keySet())if(!key.equals(keep))keys.add(key);return keys;}
    void restore(List<Tab> restored,String preferredActive){
        tabs.clear();
        if(restored!=null)for(Tab tab:restored){
            if(tab==null||tab.key==null||tab.title==null||tabs.containsKey(tab.key))continue;
            tabs.put(tab.key,tab);
        }
        active=tabs.containsKey(preferredActive)?preferredActive:(tabs.isEmpty()?null:new ArrayList<>(tabs.keySet()).get(tabs.size()-1));
    }
    void retain(Set<String> keys){for(String key:new ArrayList<>(tabs.keySet()))if(!keys.contains(key))remove(key);}
}
