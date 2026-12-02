package ai.omiro.openpocket;

import java.text.BreakIterator;
import java.util.*;

/** Extract representative sentences in their original order, entirely offline. */
final class LocalSummary {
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
        List<Integer> selected=new ArrayList<>(ranked.subList(0,Math.min(3,ranked.size())));
        Collections.sort(selected);
        List<String> lines=new ArrayList<>();
        for(int i:selected)lines.add(sentences.get(i));
        return String.join("\n\n",lines);
    }
}
