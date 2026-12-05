package ai.omiro.openpocket;

import java.text.BreakIterator;
import java.util.Locale;

/** Display-only formatting. Shared text and agent payloads keep the original transcript. */
final class TranscriptReader {
    static String format(String text,String ends){
        if(text==null || text.isEmpty())return "";
        if(ends!=null && !ends.isEmpty()){
            StringBuilder timed=new StringBuilder();
            int offset=0, codePoints=0, chunk=0;
            try{
                for(String value:ends.split(",",-1)){
                    int next=Integer.parseInt(value);
                    if(next<codePoints)break;
                    int end=text.offsetByCodePoints(offset,next-codePoints);
                    String part=text.substring(offset,end).trim();
                    if(!part.isEmpty()){
                        long seconds=(long)chunk*AudioChunks.CHUNK_SECONDS;
                        if(timed.length()>0)timed.append("\n\n");
                        timed.append(String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60))
                            .append('\n').append(part);
                    }
                    codePoints=next;
                    offset=end;
                    chunk++;
                }
                if(offset==text.length())return timed.toString();
            }catch(NumberFormatException | IndexOutOfBoundsException invalidOffsets){
                // Fall back to the saved text if boundary metadata is incomplete.
            }
        }
        StringBuilder result=new StringBuilder();
        BreakIterator sentences=BreakIterator.getSentenceInstance();
        for(String line:text.split("\\R")){
            if(line.isBlank())continue;
            if(result.length()>0)result.append("\n\n");
            sentences.setText(line);
            int length=0;
            for(int start=sentences.first(),end=sentences.next();end!=BreakIterator.DONE;start=end,end=sentences.next()){
                if(length>=260){
                    result.append("\n\n");
                    length=0;
                }else if(length>0)result.append(' ');
                String sentence=line.substring(start,end).trim();
                result.append(sentence);
                length+=sentence.length();
            }
        }
        return result.toString();
    }
}
