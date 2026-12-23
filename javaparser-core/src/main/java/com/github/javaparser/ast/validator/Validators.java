/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.validator;

import com.github.javaparser.Problem;
import com.github.javaparser.ast.Node;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A validator that will call a collection of validators.
 */
public class Validators implements Validator {

    private final List<Validator> validators = new ArrayList<>();

    public Validators(Validator... validators) {
        this.validators.addAll(Arrays.asList(validators));
    }

    public List<Validator> getValidators() {
        return validators;
    }

    public Validators remove(Validator validator) {
        if (!validators.remove(validator)) {
            throw new AssertionError("Trying to remove a validator that isn't there.");
        }
        return this;
    }

    public Validators replace(Validator oldValidator, Validator newValidator) {
        remove(oldValidator);
        add(newValidator);
        return this;
    }

    public Validators add(Validator newValidator) {
        validators.add(newValidator);
        return this;
    }

    @Override
    public void accept(Node node, ProblemReporter problemReporter) {
        List<Validator> flattened = new ArrayList<>();
        collectValidators(this, flattened);
        int index = 0;
        while (index < flattened.size()) {
            if (isBatchable(flattened.get(index))) {
                int end = index + 1;
                while (end < flattened.size() && isBatchable(flattened.get(end))) {
                    end++;
                }
                acceptBatch(node, flattened.subList(index, end), problemReporter);
                index = end;
            } else {
                flattened.get(index).accept(node, problemReporter);
                index++;
            }
        }
    }

    private static void collectValidators(Validator validator, List<Validator> result) {
        if (validator instanceof Validators) {
            for (Validator child : ((Validators) validator).getValidators()) {
                collectValidators(child, result);
            }
        } else {
            result.add(validator);
        }
    }

    private static boolean isBatchable(Validator validator) {
        return validator instanceof SingleNodeTypeValidator || validator instanceof TreeVisitorValidator;
    }

    @SuppressWarnings("unchecked")
    private static void acceptBatch(Node node, List<Validator> batch, ProblemReporter problemReporter) {
        int size = batch.size();
        List<Problem>[] problems = new List[size];
        ProblemReporter[] reporters = new ProblemReporter[size];
        List<SingleNodeTypeValidator<?>> singleValidators = new ArrayList<>();
        List<ProblemReporter> singleReporters = new ArrayList<>();
        List<TreeVisitorValidator> treeValidators = new ArrayList<>();
        List<ProblemReporter> treeReporters = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            final int index = i;
            reporters[i] = new ProblemReporter(problem -> {
                List<Problem> validatorProblems = problems[index];
                if (validatorProblems == null) {
                    validatorProblems = new ArrayList<>();
                    problems[index] = validatorProblems;
                }
                validatorProblems.add(problem);
            });
            Validator validator = batch.get(i);
            if (validator instanceof SingleNodeTypeValidator) {
                SingleNodeTypeValidator<?> single = (SingleNodeTypeValidator<?>) validator;
                single.validateNode(node, reporters[i]);
                singleValidators.add(single);
                singleReporters.add(reporters[i]);
            } else {
                treeValidators.add((TreeVisitorValidator) validator);
                treeReporters.add(reporters[i]);
            }
        }
        walk(node, singleValidators, singleReporters, treeValidators, treeReporters, new HashMap<>());
        for (int i = 0; i < size; i++) {
            List<Problem> validatorProblems = problems[i];
            if (validatorProblems != null) {
                for (Problem problem : validatorProblems) {
                    problemReporter.report(problem);
                }
            }
        }
    }

    private static void walk(
            Node node,
            List<SingleNodeTypeValidator<?>> singleValidators,
            List<ProblemReporter> singleReporters,
            List<TreeVisitorValidator> treeValidators,
            List<ProblemReporter> treeReporters,
            Map<Class<?>, int[]> matchingSingleIndices) {
        int[] indices = matchingSingleIndices.get(node.getClass());
        if (indices == null) {
            int count = 0;
            for (SingleNodeTypeValidator<?> validator : singleValidators) {
                if (validator.nodeType().isInstance(node)) {
                    count++;
                }
            }
            indices = new int[count];
            int position = 0;
            for (int i = 0; i < singleValidators.size(); i++) {
                if (singleValidators.get(i).nodeType().isInstance(node)) {
                    indices[position++] = i;
                }
            }
            matchingSingleIndices.put(node.getClass(), indices);
        }
        for (int index : indices) {
            singleValidators.get(index).validateNode(node, singleReporters.get(index));
        }
        for (int i = 0; i < treeValidators.size(); i++) {
            treeValidators.get(i).validateNode(node, treeReporters.get(i));
        }
        for (Node child : node.getChildNodes()) {
            walk(child, singleValidators, singleReporters, treeValidators, treeReporters, matchingSingleIndices);
        }
    }
}
