package autograder;

import org.antlr.v4.runtime.*;
import varlang.parser.*; 

@SuppressWarnings("deprecation")

/**
 * Extending Arithlang reader to use custom error listener
 * @author CallumLindars
 */
public class AutograderReader extends varlang.Reader {
    public AutograderErrorListener lexerErrorListener = new AutograderErrorListener();
    public AutograderErrorListener parserErrorListener = new AutograderErrorListener();

    @Override 
    protected Lexer getLexer(org.antlr.v4.runtime.ANTLRInputStream s) {
        Lexer lexer = super.getLexer(s);
        lexer.removeErrorListeners();
        lexer.addErrorListener(lexerErrorListener);

		return lexer;
	}
	
    @Override 
	protected VarLangParser getParser(org.antlr.v4.runtime.CommonTokenStream s) {
        VarLangParser parser = super.getParser(s);
        parser.removeErrorListeners();
        parser.addErrorListener(parserErrorListener);

		return parser;
	}
}
