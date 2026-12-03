package ai.omiro.openpocket;

import java.text.BreakIterator;
import java.util.*;

/** Extract representative sentences in their original order, entirely offline. */
final class LocalSummary {
    static boolean available(String stage,boolean rerunning){
        return !"audio_removed".equals(stage) && (!"transcribe".equals(stage) || rerunning);
    }

    static void compute(String text,android.app.Activity activity,java.util.function.Consumer<String> result){
        new Thread(()->{
            String summary=extract(text);
            activity.runOnUiThread(()->{
                if(!activity.isFinishing() && !activity.isDestroyed())result.accept(summary);
            });
        },"recording-summary").start();
    }

    static String extract(String text) {
        BreakIterator boundaries=BreakIterator.getSentenceInstance();
        boundaries.setText(text);
        List<String> sentences=new ArrayList<>();
        List<Set<String>> terms=new ArrayList<>();
        Map<String,Integer> counts=new HashMap<>();
        int start=boundaries.first();
        for(int end=boundaries.next();end!=BreakIterator.DONE;start=end,end=boundaries.next()){
            String sentence=text.substring(start,end).trim();
            if(sentence.isEmpty())continue;
            sentences.add(sentence);
            Set<String> words=new HashSet<>(Arrays.asList(sentence.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")));
            words.removeIf(word->word.length()<4);
            terms.add(words);
            for(String word:words)counts.merge(word,1,Integer::sum);
        }
        List<Integer> ranked=new ArrayList<>();
        for(int i=0;i<sentences.size();i++)ranked.add(i);
        ranked.sort(Comparator.comparingDouble((Integer i)->terms.get(i).stream().mapToInt(counts::get).sum()/Math.sqrt(Math.max(1,terms.get(i).size()))).reversed());
        List<Integer> selected=new ArrayList<>(ranked.subList(0,Math.min(3,(ranked.size()+2)/3)));
        Collections.sort(selected);
        List<String> lines=new ArrayList<>();
        for(int i:selected){
            String line=sentences.get(i);
            if(line.length()>300){
                int end=line.offsetByCodePoints(0,Math.min(280,line.codePointCount(0,line.length())));
                int space=line.lastIndexOf(' ',end);
                line=line.substring(0,space>end/2?space:end)+"…";
            }
            lines.add(line);
        }
        return String.join("\n\n",lines);
    }
}
