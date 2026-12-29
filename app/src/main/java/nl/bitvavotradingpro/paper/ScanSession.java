package nl.bitvavotradingpro.paper;

import java.util.Collection;

/** One instance per user-started service; persisted snapshots do not replace rolling market history. */
final class ScanSession {
    interface Repository {
        Engine load() throws Exception;
        void save(Engine engine) throws Exception;
    }
    private final Repository repository;
    private Engine engine;
    ScanSession(Repository repository){this.repository=repository;}
    Engine process(Collection<Engine.Quote> quotes,long now)throws Exception{
        if(engine==null)engine=repository.load();
        try{
            engine.step(quotes,now);
            repository.save(engine);
            return engine;
        }catch(Exception e){
            // After persistence errors do not continue from uncommitted in-memory orders.
            engine=null;
            throw e;
        }
    }
}
