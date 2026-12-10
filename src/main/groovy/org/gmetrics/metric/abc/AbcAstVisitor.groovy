/*
* Copyright 2009 the original author or authors.
*
* Licensed under the Apache License, Version 2.0 (the "License");
* you may not use this file except in compliance with the License.
* You may obtain a copy of the License at
*
*      http://www.apache.org/licenses/LICENSE-2.0
*
* Unless required by applicable law or agreed to in writing, software
* distributed under the License is distributed on an "AS IS" BASIS,
* WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
* See the License for the specific language governing permissions and
* limitations under the License.
*/
package org.gmetrics.metric.abc

import org.gmetrics.util.AstUtil
import org.codehaus.groovy.ast.expr.*
import org.codehaus.groovy.ast.stmt.*
import org.gmetrics.metric.AbstractAstVisitor
import org.codehaus.groovy.ast.MethodNode

/**
 * AST Visitor for calculating the ABC Metric for a class/method.
 *
 * @see AbcMetric
 *
 * See http://www.softwarerenovation.com/ABCMetric.pdf
 *
 * @author Chris Mair
 */
class AbcAstVisitor extends AbstractAstVisitor {

    private static final ASSIGNMENT_OPERATIONS =
        ['=', '++', '--', '+=', '-=', '/=', '*=', '%=', '<<=', '>>=', '>>>=', '&=', '|=', '^=', '?=']
    private static final COMPARISON_OPERATIONS = ['<', '>', '>=', '<=', '==', '!=', '<=>', '=~', '==~', '===', '!==', 'in', '!in', 'instanceof', '!instanceof']
    private static final BOOLEAN_LOGIC_OPERATIONS = ['&&', '||', '==>']      // '==>' (implication) is Groovy 5+

    int numberOfAssignments = 0
    int numberOfBranches = 0
    int numberOfConditions = 0
    private boolean visited = false

    void visitMethod(MethodNode methodNode) {
        if (!isSyntheticNonRunMethod(methodNode)  && !AstUtil.isAbstractMethod(methodNode)) {
            this.visited = true
            super.visitMethod(methodNode)
        }
    }

    void visitBinaryExpression(BinaryExpression expression) {
        handleExpressionContainingOperation(expression)
        super.visitBinaryExpression(expression)
    }

    void visitPrefixExpression(PrefixExpression expression) {
        handleExpressionContainingOperation(expression)
        super.visitPrefixExpression(expression)
    }

    void visitPostfixExpression(PostfixExpression expression) {
        handleExpressionContainingOperation(expression)
        super.visitPostfixExpression(expression)
    }

    void visitMethodCallExpression(MethodCallExpression call)  {
        if (!isGeneratedSwitchExpressionCall(call)) {
            numberOfBranches ++
        }
        super.visitMethodCallExpression(call)
    }

    void visitPropertyExpression(PropertyExpression expression) {
        // Treat a property access as a method call
        numberOfBranches ++
        super.visitPropertyExpression(expression)
    }

    void visitConstructorCallExpression(ConstructorCallExpression call) {
        numberOfBranches ++
        super.visitConstructorCallExpression(call)
    }

    void visitIfElse(IfStatement ifElse) {
        if (isFirstVisit(ifElse) && isNotEmptyStatement(ifElse.elseBlock)) {
            numberOfConditions ++
        }
        super.visitIfElse(ifElse)
    }

    // KNOWN LIMITATION (#35): On Groovy 6+, the 'default' of a switch *expression* is not counted.
    // Groovy 4 and 5 turn a switch expression into a SwitchStatement, so it comes through here.
    // Groovy 6 has a separate SwitchExpression node, visited through visitSwitchExpression(),
    // which does not call this method. Its cases are still counted, in visitCaseStatement(),
    // but its default arrives as an ordinary statement that cannot be recognized.
    // GMetrics compiles against Groovy 4, which has no SwitchExpression class, so this visitor
    // cannot override visitSwitchExpression(). Once the project builds against Groovy 6 or later,
    // override visitSwitchExpression(SwitchExpression) here, count its defaultStatement the same
    // way, and remove the note in docs/metrics/AbcMetric.md and in CLAUDE.md.
    void visitSwitch(SwitchStatement statement) {
        if (isNotEmptyStatement(statement.defaultStatement)) {
            numberOfConditions ++
        }
        super.visitSwitch(statement)
    }

    // Count each case as it is visited, rather than in visitSwitch(), so that the cases of
    // a Groovy 6 switch expression are counted too (see above).
    @Override
    void visitCaseStatement(CaseStatement statement) {
        numberOfConditions ++
        super.visitCaseStatement(statement)
    }

    void visitTryCatchFinally(TryCatchStatement statement) {
        numberOfConditions++                                   // for the 'try'
        numberOfConditions += statement.catchStatements.count { st -> isNotSynthetic(st) }  // for each 'catch'
        if (isNotSynthetic(statement)) {
            super.visitTryCatchFinally(statement)
        }
    }

    void visitTernaryExpression(TernaryExpression expression) {
        numberOfConditions ++
        super.visitTernaryExpression(expression)
    }

    void visitBooleanExpression(BooleanExpression booleanExpression) {
        if (isSingleVariable(booleanExpression.expression)) {
            numberOfConditions++
        }
        super.visitBooleanExpression(booleanExpression)
    }

    void visitNotExpression(NotExpression notExpression) {
        if (isSingleVariable(notExpression.expression)) {
            numberOfConditions++
        }
        super.visitNotExpression(notExpression)
    }

    //--------------------------------------------------------------------------
    // Internal helper methods
    //--------------------------------------------------------------------------

    private void handleExpressionContainingOperation(Expression expression) {
        if (isSynthetic(expression)) {
            return
        }
        def operationName = expression.operation.text
        if (operationName in ASSIGNMENT_OPERATIONS && !isFinalVariableDeclaration(expression)) {
            numberOfAssignments ++
        }
        if (operationName.contains('[') && expression.safe) {
            numberOfBranches ++
        }
        if (operationName in COMPARISON_OPERATIONS) {
            numberOfConditions ++
        }
        if (operationName in BOOLEAN_LOGIC_OPERATIONS) {
            numberOfConditions += countUnaryConditionals(expression)
        }
    }

    // Use Groovy dynamic dispatch to achieve pseudo-polymorphism.
    // Call appropriate countUnaryConditionals() logic based on type of expression

    private int countUnaryConditionals(BinaryExpression binaryExpression) {
        def count = 0
        def operationName = binaryExpression.operation.text
        if (operationName in BOOLEAN_LOGIC_OPERATIONS) {
            if (isSingleVariable(binaryExpression.leftExpression)) {
                count ++
            }
            if (isSingleVariable(binaryExpression.rightExpression)) {
                count ++
            }
        }
        return count
    }

    @SuppressWarnings('UnusedPrivateMethodParameter')
    private int countUnaryConditionals(Expression expression) {     // Not necessary?
        return 0
    }

    private boolean isSingleVariable(expression) {
        return expression instanceof VariableExpression
    }

    private boolean isFinalVariableDeclaration(expression) {
        return expression instanceof DeclarationExpression &&
            AstUtil.isFinalVariable(expression, sourceCode)
    }

    /**
     * Groovy 4 and 5 turn a switch expression into a closure holding a switch statement,
     * then call it, e.g. <code>{ def __$$sev0 = x; switch (__$$sev0) { ... } }.call()</code>.
     * That call is not in the source code, so it should not count as a branch.
     */
    private boolean isGeneratedSwitchExpressionCall(MethodCallExpression call) {
        if (call.methodAsString != 'call' || !(call.objectExpression instanceof ClosureExpression)) {
            return false
        }
        def code = call.objectExpression.code
        def firstStatement = code instanceof BlockStatement && code.statements ? code.statements[0] : null
        if (!(firstStatement instanceof ExpressionStatement) || !(firstStatement.expression instanceof DeclarationExpression)) {
            return false
        }
        def declaration = firstStatement.expression
        return isSynthetic(declaration) &&
            declaration.leftExpression instanceof VariableExpression &&
            declaration.leftExpression.name.startsWith('__$$sev')
    }

    private boolean isNotEmptyStatement(Statement statement) {
        statement.class != EmptyStatement && isNotSynthetic(statement)
    }

}
